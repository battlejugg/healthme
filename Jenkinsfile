pipeline {
    agent any
    
    environment {
        SERVER_URL = 'http://your-server:9090'
        SERVER_PATH = "${WORKSPACE}/mock_server"
    }
    
    stages {
        stage('Checkout') {
            steps {
                checkout scm
            }
        }
        
        stage('Install Dependencies') {
            steps {
                dir('mock_server') {
                    bat 'npm ci'
                }
            }
        }
        
        stage('Start Service') {
            steps {
                dir('mock_server') {
                    bat '''
                        start /B node server.js
                        timeout /t 5 /nobreak
                    '''
                }
            }
        }
        
        stage('Verify Deployment') {
            steps {
                dir('mock_server') {
                    powershell '''
                        .\\deployment-verify.ps1 -ServerUrl $env:SERVER_URL -ServerPath $env:SERVER_PATH
                    '''
                }
            }
            post {
                always {
                    archiveArtifacts artifacts: 'mock_server/logs/*.txt', allowEmptyArchive: true
                }
            }
        }
        
        stage('Cleanup') {
            steps {
                bat '''
                    taskkill /F /IM node.exe 2>nul || exit 0
                '''
            }
        }
    }
    
    post {
        success {
            echo '✓ Deployment verification PASSED'
            // 这里可以添加通知逻辑（邮件、Slack等）
        }
        failure {
            echo '✗ Deployment verification FAILED'
            // 这里可以添加通知逻辑（邮件、Slack等）
        }
    }
}
