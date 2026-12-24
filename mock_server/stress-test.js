#!/usr/bin/env node
// HealthMe Server Stress Test - Node.js version
// Uses native async/await for efficient high-concurrency testing

const http = require('http');
const net = require('net');
const { spawn } = require('child_process');
const fs = require('fs');
const path = require('path');

const config = {
    maxConcurrent: parseInt(process.argv.find(a => a.startsWith('--max='))?.split('=')[1]) || 2000,
    stepSize: parseInt(process.argv.find(a => a.startsWith('--step='))?.split('=')[1]) || 100,
    durationPerLevel: parseInt(process.argv.find(a => a.startsWith('--duration='))?.split('=')[1]) || 30,
    serverUrl: process.argv.find(a => a.startsWith('--url='))?.split('=')[1] || 'http://localhost:9090',
    autoRestart: process.argv.includes('--auto-restart'),
    serverPath: process.argv.find(a => a.startsWith('--server-path='))?.split('=')[1] || path.join(__dirname),
    reportFile: path.join(__dirname, 'logs', 'stress-test-report.txt'),
    crashLogFile: path.join(__dirname, 'logs', 'stress-test-crash.log'),
};

// Ensure logs directory
const logsDir = path.join(__dirname, 'logs');
if (!fs.existsSync(logsDir)) fs.mkdirSync(logsDir, { recursive: true });

// Health check
function healthCheck() {
    return new Promise((resolve) => {
        const req = http.get(`${config.serverUrl}/health`, { timeout: 5000 }, (res) => {
            let data = '';
            res.on('data', chunk => data += chunk);
            res.on('end', () => {
                try {
                    const json = JSON.parse(data);
                    resolve({ healthy: true, uptime: json.uptime });
                } catch { resolve({ healthy: false, message: 'Parse error' }); }
            });
        });
        req.on('error', (e) => resolve({ healthy: false, message: e.message }));
        req.on('timeout', () => { req.destroy(); resolve({ healthy: false, message: 'Timeout' }); });
    });
}

// Restart service
function restartService() {
    return new Promise((resolve) => {
        console.log('  >> Restarting service...');
        const crashInfo = `[${new Date().toISOString()}] Crash detected, restarting...\n`;
        fs.appendFileSync(config.crashLogFile, crashInfo);

        // Kill existing node processes for server (only those running server.js)
        try {
            const { execSync } = require('child_process');
            const result = execSync('Get-Process -Name node -ErrorAction SilentlyContinue | Where-Object { $_.CommandLine -like "*server.js*" } | Select-Object -ExpandProperty Id', { 
                shell: 'powershell',
                encoding: 'utf8'
            }).trim();
            
            if (result) {
                const pids = result.split('\n').map(p => p.trim()).filter(p => p);
                pids.forEach(pid => {
                    try {
                        execSync(`Stop-Process -Id ${pid} -Force`, { shell: 'powershell' });
                    } catch {}
                });
            }
        } catch {}

        setTimeout(() => {
            const proc = spawn('node', ['server.js'], {
                cwd: config.serverPath,
                detached: true,
                stdio: 'ignore',
                windowsHide: true
            });
            proc.unref();

            setTimeout(async () => {
                const health = await healthCheck();
                if (health.healthy) {
                    console.log(`  >> Restart OK (PID: ${proc.pid})`);
                    fs.appendFileSync(config.crashLogFile, `  Restart OK: PID ${proc.pid}\n`);
                    resolve(true);
                } else {
                    console.log(`  >> Restart FAILED: ${health.message}`);
                    resolve(false);
                }
            }, 3000);
        }, 2000);
    });
}

// HTTP concurrency test
async function testHttpConcurrency(concurrency, duration) {
    const startTime = Date.now();
    const endTime = startTime + duration * 1000;
    let totalRequests = 0, successCount = 0, failureCount = 0;
    const responseTimes = [];

    const makeRequest = async () => {
        while (Date.now() < endTime) {
            const sw = Date.now();
            try {
                await new Promise((resolve, reject) => {
                    const req = http.get(`${config.serverUrl}/health`, { timeout: 5000 }, (res) => {
                        res.resume();
                        res.on('end', () => {
                            const elapsed = Date.now() - sw;
                            if (res.statusCode === 200) {
                                successCount++;
                                responseTimes.push(elapsed);
                            } else {
                                failureCount++;
                            }
                            totalRequests++;
                            resolve();
                        });
                    });
                    req.on('error', () => { failureCount++; totalRequests++; resolve(); });
                    req.on('timeout', () => { req.destroy(); failureCount++; totalRequests++; resolve(); });
                });
            } catch {
                failureCount++;
                totalRequests++;
            }
        }
    };

    // Launch concurrent workers
    const workers = [];
    for (let i = 0; i < concurrency; i++) {
        workers.push(makeRequest());
    }
    await Promise.all(workers);

    return { totalRequests, successCount, failureCount, responseTimes };
}

// WebSocket/TCP concurrency test
async function testWebSocketConcurrency(concurrency, duration) {
    const url = new URL(config.serverUrl);
    const host = url.hostname;
    const port = parseInt(url.port);
    const endTime = Date.now() + duration * 1000;
    let totalConnections = 0, successCount = 0, failureCount = 0;
    const connectionTimes = [];

    const makeConnection = async () => {
        while (Date.now() < endTime) {
            const sw = Date.now();
            try {
                await new Promise((resolve) => {
                    const tcp = new net.Socket();
                    tcp.setTimeout(5000);
                    tcp.connect(port, host, () => {
                        const elapsed = Date.now() - sw;
                        // Send WebSocket upgrade request
                        const request = `GET /socket.io/?EIO=4&transport=websocket HTTP/1.1\r\nHost: ${host}:${port}\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n\r\n`;
                        tcp.write(request);
                        setTimeout(() => {
                            successCount++;
                            connectionTimes.push(elapsed);
                            totalConnections++;
                            tcp.destroy();
                            resolve();
                        }, 100);
                    });
                    tcp.on('error', () => { failureCount++; totalConnections++; tcp.destroy(); resolve(); });
                    tcp.on('timeout', () => { failureCount++; totalConnections++; tcp.destroy(); resolve(); });
                });
            } catch {
                failureCount++;
                totalConnections++;
            }
            // Small delay between connections
            await new Promise(r => setTimeout(r, 50));
        }
    };

    const workers = [];
    for (let i = 0; i < concurrency; i++) {
        workers.push(makeConnection());
    }
    await Promise.all(workers);

    return { totalConnections, successCount, failureCount, connectionTimes };
}

// Statistics
function getStats(values) {
    if (values.length === 0) return { avg: 0, min: 0, max: 0, p95: 0, p99: 0 };
    const sorted = [...values].sort((a, b) => a - b);
    const avg = sorted.reduce((a, b) => a + b, 0) / sorted.length;
    return {
        avg: Math.round(avg * 100) / 100,
        min: sorted[0],
        max: sorted[sorted.length - 1],
        p95: sorted[Math.floor(sorted.length * 0.95)],
        p99: sorted[Math.floor(sorted.length * 0.99)]
    };
}

// Main
async function main() {
    const report = [];
    report.push('='.repeat(80));
    report.push('HealthMe Server Stress Test Report');
    report.push('='.repeat(80));
    report.push(`Test Time: ${new Date().toISOString()}`);
    report.push(`Server URL: ${config.serverUrl}`);
    report.push(`Max Concurrent: ${config.maxConcurrent}`);
    report.push(`Step Size: ${config.stepSize}`);
    report.push(`Duration Per Level: ${config.durationPerLevel}s`);
    report.push(`Auto Restart: ${config.autoRestart}`);
    report.push('='.repeat(80));
    report.push('');

    console.log('========================================');
    console.log('  HealthMe Server Stress Test');
    console.log('========================================');
    console.log('');
    console.log('Config:');
    console.log(`  Max Concurrent: ${config.maxConcurrent}`);
    console.log(`  Step Size: ${config.stepSize}`);
    console.log(`  Duration Per Level: ${config.durationPerLevel}s`);
    console.log(`  Server URL: ${config.serverUrl}`);
    console.log(`  Auto Restart: ${config.autoRestart}`);
    console.log('');

    const testStartTime = Date.now();
    let currentConcurrency = config.stepSize;
    let breakPoint = null;
    let crashCount = 0;
    let restartCount = 0;

    console.log('Starting stress test...');
    console.log('');

    while (currentConcurrency <= config.maxConcurrent) {
        // Health check
        process.stdout.write('  [Health Check]');
        const health = await healthCheck();

        if (!health.healthy) {
            console.log(` FAILED: ${health.message}`);
            crashCount++;
            report.push(`\nCrash Event #${crashCount} at concurrency ${currentConcurrency}: ${health.message}`);

            if (config.autoRestart) {
                const ok = await restartService();
                if (ok) {
                    restartCount++;
                    console.log('  >> Waiting for stabilization...');
                    await new Promise(r => setTimeout(r, 10000));
                    continue;
                } else {
                    console.log('  >> Auto-restart failed, test terminated');
                    breakPoint = currentConcurrency;
                    break;
                }
            } else {
                console.log('  >> Service unavailable (use --auto-restart)');
                breakPoint = currentConcurrency;
                break;
            }
        } else {
            console.log(` OK (uptime: ${Math.round(health.uptime)}s)`);
        }

        console.log('========================================');
        console.log(`Concurrency Level: ${currentConcurrency}`);
        console.log('========================================');
        console.log('');

        // HTTP test
        process.stdout.write(`  [1/2] HTTP concurrency test (${config.durationPerLevel}s)...`);
        const httpResults = await testHttpConcurrency(currentConcurrency, config.durationPerLevel);
        const httpStats = getStats(httpResults.responseTimes);
        const httpRate = httpResults.totalRequests > 0
            ? Math.round((httpResults.successCount / httpResults.totalRequests) * 10000) / 100
            : 0;
        const httpRPS = Math.round((httpResults.totalRequests / config.durationPerLevel) * 100) / 100;

        console.log(` Done`);
        console.log(`    Total: ${httpResults.totalRequests}, Success: ${httpResults.successCount}, Failed: ${httpResults.failureCount}`);
        console.log(`    Rate: ${httpRate}%, Throughput: ${httpRPS} req/s`);
        console.log(`    Latency - Avg: ${httpStats.avg}ms, P95: ${httpStats.p95}ms, P99: ${httpStats.p99}ms, Max: ${httpStats.max}ms`);
        console.log('');

        // WebSocket test
        process.stdout.write(`  [2/2] WebSocket concurrency test (${config.durationPerLevel}s)...`);
        const wsResults = await testWebSocketConcurrency(currentConcurrency, config.durationPerLevel);
        const wsStats = getStats(wsResults.connectionTimes);
        const wsRate = wsResults.totalConnections > 0
            ? Math.round((wsResults.successCount / wsResults.totalConnections) * 10000) / 100
            : 0;
        const wsCPS = Math.round((wsResults.totalConnections / config.durationPerLevel) * 100) / 100;

        console.log(` Done`);
        console.log(`    Total: ${wsResults.totalConnections}, Success: ${wsResults.successCount}, Failed: ${wsResults.failureCount}`);
        console.log(`    Rate: ${wsRate}%, Connect Rate: ${wsCPS} conn/s`);
        console.log(`    Latency - Avg: ${wsStats.avg}ms, P95: ${wsStats.p95}ms, P99: ${wsStats.p99}ms, Max: ${wsStats.max}ms`);
        console.log('');

        // Record to report
        report.push(`Concurrency: ${currentConcurrency}`);
        report.push(`  HTTP: Total=${httpResults.totalRequests}, Success=${httpResults.successCount}, Failed=${httpResults.failureCount}, Rate=${httpRate}%, RPS=${httpRPS}`);
        report.push(`    Latency: Avg=${httpStats.avg}ms, P95=${httpStats.p95}ms, P99=${httpStats.p99}ms, Max=${httpStats.max}ms`);
        report.push(`  WebSocket: Total=${wsResults.totalConnections}, Success=${wsResults.successCount}, Failed=${wsResults.failureCount}, Rate=${wsRate}%, CPS=${wsCPS}`);
        report.push(`    Latency: Avg=${wsStats.avg}ms, P95=${wsStats.p95}ms, P99=${wsStats.p99}ms, Max=${wsStats.max}ms`);
        report.push('');

        // Check break conditions
        const overallRate = (httpRate + wsRate) / 2;
        if (overallRate < 90) {
            // Check if service crashed
            const health = await healthCheck();
            if (!health.healthy) {
                console.log('  >> Service crashed during test');
                crashCount++;
                report.push(`\nCrash Event #${crashCount} at concurrency ${currentConcurrency}: Service crashed during test`);

                if (config.autoRestart) {
                    const ok = await restartService();
                    if (ok) {
                        restartCount++;
                        console.log('  >> Waiting for stabilization...');
                        await new Promise(r => setTimeout(r, 10000));
                        continue; // Retry this concurrency level
                    } else {
                        console.log('  >> Auto-restart failed, test terminated');
                        breakPoint = currentConcurrency;
                        break;
                    }
                } else {
                    console.log('  >> Service unavailable (use --auto-restart)');
                    breakPoint = currentConcurrency;
                    break;
                }
            } else {
                breakPoint = currentConcurrency;
                console.log('  >> Rate below 90%, test interrupted');
                break;
            }
        }
        if (httpStats.p99 > 5000 || wsStats.p99 > 5000) {
            breakPoint = currentConcurrency;
            console.log('  >> Latency too high (P99 > 5s), test interrupted');
            break;
        }

        currentConcurrency += config.stepSize;
    }

    const testDuration = (Date.now() - testStartTime) / 1000 / 60;

    // Summary
    report.push('='.repeat(80));
    report.push('Summary');
    report.push('='.repeat(80));
    report.push(`Duration: ${Math.round(testDuration * 100) / 100} min`);
    report.push(`Max Tested: ${breakPoint || config.maxConcurrent}`);
    report.push(`Crash Count: ${crashCount}`);
    report.push(`Restart Count: ${restartCount}`);
    if (breakPoint) {
        report.push(`Bottleneck: Concurrency ${breakPoint}`);
    } else {
        report.push(`Bottleneck: None (stable at ${config.maxConcurrent})`);
    }
    report.push('='.repeat(80));

    console.log('========================================');
    console.log('  Test Complete');
    console.log('========================================');
    console.log('');
    console.log(`  Duration: ${Math.round(testDuration * 100) / 100} min`);
    console.log(`  Crashes: ${crashCount}`);
    console.log(`  Restarts: ${restartCount}`);
    if (breakPoint) {
        console.log(`  Bottleneck: Concurrency ${breakPoint}`);
    } else {
        console.log(`  Bottleneck: None`);
    }
    console.log('');
    console.log(`  Report: ${config.reportFile}`);
    console.log(`  Crash Log: ${config.crashLogFile}`);

    fs.writeFileSync(config.reportFile, report.join('\n'), 'utf8');
}

main().catch(console.error);
