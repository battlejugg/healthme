/**
 * 纯 JS 图形验证码渲染器（零依赖，输出 base64 PNG）
 *
 * 为什么不用 svg-captcha：其 <text> 元素在 com.caverock:androidsvg 上字体度量与
 * transform 支持不全，实测易渲染成空白图；而 WebView 渲染 150x60 小图代价过高。
 * 这里用 Node 内置 zlib 手写 PNG 编码器 + 5x7 点阵字体，App 端只需
 * Base64.decode + BitmapFactory.decodeByteArray，渲染路径最短且 100% 可靠。
 *
 * 抗 OCR 强度定位：挡住无 OCR 脚本、抬高清单化成本，不承诺对抗打码平台。
 */
const zlib = require('zlib');
const crypto = require('crypto');

// 去混淆字符集：剔除 0/O、1/I 等易混字符
const CHARSET = '2345789ABCDEFGHJKLMNPQRSTUVWXYZ';

/**
 * 5x7 点阵字体：每字形 7 行、每行 5 列，'#' 为实心。
 * 行之间用 '/' 分隔，便于人工核对。
 */
const GLYPHS = {
  '2': '.###./#...#/....#/...#./..#../.#.../#####',
  '3': '.###./#...#/....#/..##./....#/#...#/.###.',
  '4': '...#./..##./.#.#./#..#./#####/...#./...#.',
  '5': '#####/#..../#..../####./....#/#...#/.###.',
  '7': '#####/....#/...#./..#../.#.../.#.../.#...',
  '8': '.###./#...#/#...#/.###./#...#/#...#/.###.',
  '9': '.###./#...#/#...#/.####/....#/...#./.##..',
  'A': '.###./#...#/#...#/#####/#...#/#...#/#...#',
  'B': '####./#...#/#...#/####./#...#/#...#/####.',
  'C': '.###./#...#/#..../#..../#..../#...#/.###.',
  'D': '####./#...#/#...#/#...#/#...#/#...#/####.',
  'E': '#####/#..../#..../####./#..../#..../#####',
  'F': '#####/#..../#..../####./#..../#..../#....',
  'G': '.###./#...#/#..../#.###/#...#/#...#/.###.',
  'H': '#...#/#...#/#...#/#####/#...#/#...#/#...#',
  'J': '..###/...#./...#./...#./...#./#..#./.##..',
  'K': '#...#/#..#./#.#../##.../#.#../#..#./#...#',
  'L': '#..../#..../#..../#..../#..../#..../#####',
  'M': '#...#/##.##/#.#.#/#...#/#...#/#...#/#...#',
  'N': '#...#/##..#/#.#.#/#..##/#...#/#...#/#...#',
  'P': '####./#...#/#...#/####./#..../#..../#....',
  'Q': '.###./#...#/#...#/#...#/#.#.#/#..#./.##.#',
  'R': '####./#...#/#...#/####./#.#../#..#./#...#',
  'S': '.####/#..../#..../.###./....#/....#/####.',
  'T': '#####/..#../..#../..#../..#../..#../..#..',
  'U': '#...#/#...#/#...#/#...#/#...#/#...#/.###.',
  'V': '#...#/#...#/#...#/#...#/#...#/.#.#./..#..',
  'W': '#...#/#...#/#...#/#...#/#.#.#/##.##/#...#',
  'X': '#...#/#...#/.#.#./..#../.#.#./#...#/#...#',
  'Y': '#...#/#...#/.#.#./..#../..#../..#../..#..',
  'Z': '#####/....#/...#./..#../.#.../#..../#####',
};

const GLYPH_COLS = 5;
const GLYPH_ROWS = 7;
const SCALE = 5;              // 每像素放大 5 倍 → 字形 25x35
const WIDTH = 150;
const HEIGHT = 60;
const GLYPH_W = GLYPH_COLS * SCALE;
const GLYPH_H = GLYPH_ROWS * SCALE;

// ── PNG 编码 ────────────────────────────────────────────────

const CRC_TABLE = (() => {
  const table = new Int32Array(256);
  for (let n = 0; n < 256; n++) {
    let c = n;
    for (let k = 0; k < 8; k++) {
      c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
    }
    table[n] = c;
  }
  return table;
})();

function crc32(buf) {
  let crc = -1;
  for (let i = 0; i < buf.length; i++) {
    crc = CRC_TABLE[(crc ^ buf[i]) & 0xff] ^ (crc >>> 8);
  }
  return (crc ^ -1) >>> 0;
}

function chunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length, 0);
  const typeBuf = Buffer.from(type, 'ascii');
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(crc32(Buffer.concat([typeBuf, data])), 0);
  return Buffer.concat([len, typeBuf, data, crc]);
}

/**
 * RGBA 缓冲 → PNG Buffer
 */
function encodePng(width, height, rgba) {
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8;   // bit depth
  ihdr[9] = 6;   // color type: RGBA
  ihdr[10] = 0;  // compression
  ihdr[11] = 0;  // filter
  ihdr[12] = 0;  // interlace

  // 每行前置一个 filter 字节（0 = None）
  const raw = Buffer.alloc(height * (1 + width * 4));
  for (let y = 0; y < height; y++) {
    const rowStart = y * (1 + width * 4);
    raw[rowStart] = 0;
    rgba.copy(raw, rowStart + 1, y * width * 4, (y + 1) * width * 4);
  }

  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', ihdr),
    chunk('IDAT', zlib.deflateSync(raw, { level: 9 })),
    chunk('IEND', Buffer.alloc(0)),
  ]);
}

// ── 绘制 ────────────────────────────────────────────────────

function randInt(min, max) {
  return min + Math.floor(Math.random() * (max - min + 1));
}

function randomDarkColor() {
  // 深色但彼此有区分度，避免与浅灰背景混淆
  const channels = [randInt(10, 90), randInt(10, 90), randInt(10, 90)];
  // 至少一个通道相对突出，保证字符不是灰蒙蒙一片
  channels[randInt(0, 2)] = randInt(90, 150);
  return channels;
}

/**
 * 渲染文本为 PNG
 * @param {string} text 验证码文本（4 位，字符集内）
 * @returns {{base64: string, mime: string, width: number, height: number}}
 */
function render(text) {
  const pixels = Buffer.alloc(WIDTH * HEIGHT * 4);

  // 背景：浅灰 + 轻微渐变噪声
  for (let y = 0; y < HEIGHT; y++) {
    for (let x = 0; x < WIDTH; x++) {
      const i = (y * WIDTH + x) * 4;
      const base = 235 + Math.floor(12 * Math.sin(x / 23) * Math.cos(y / 17));
      pixels[i] = base;
      pixels[i + 1] = base;
      pixels[i + 2] = base + 4;
      pixels[i + 3] = 255;
    }
  }

  const setPixel = (x, y, r, g, b) => {
    if (x < 0 || x >= WIDTH || y < 0 || y >= HEIGHT) return;
    const i = (y * WIDTH + x) * 4;
    pixels[i] = r;
    pixels[i + 1] = g;
    pixels[i + 2] = b;
    pixels[i + 3] = 255;
  };

  const chars = String(text).toUpperCase().split('');
  const totalW = chars.length * GLYPH_W + (chars.length - 1) * 8;
  let penX = Math.floor((WIDTH - totalW) / 2);

  for (const ch of chars) {
    const glyph = GLYPHS[ch];
    if (!glyph) continue;
    const [r, g, b] = randomDarkColor();
    const shear = (Math.random() - 0.5) * 0.7;          // 逐行水平错切（倾斜感，过强会影响真人辨识）
    const offsetY = randInt(-5, 5);
    const rows = glyph.split('/');

    for (let gr = 0; gr < GLYPH_ROWS; gr++) {
      const row = rows[gr] || '.....';
      const shift = Math.round(shear * (gr - (GLYPH_ROWS - 1) / 2) * SCALE);
      for (let gc = 0; gc < GLYPH_COLS; gc++) {
        if (row[gc] !== '#') continue;
        // 放大绘制
        for (let dy = 0; dy < SCALE; dy++) {
          for (let dx = 0; dx < SCALE; dx++) {
            setPixel(
              penX + gc * SCALE + dx + shift,
              offsetY + 12 + gr * SCALE + dy,
              r, g, b
            );
          }
        }
      }
    }
    penX += GLYPH_W + 8;
  }

  // 干扰线：2 条正弦曲线，用浅灰（深色线会压住字符影响真人辨识）
  for (let n = 0; n < 2; n++) {
    const v = randInt(150, 190);
    const [r, g, b] = [v, v, v];
    const amp = randInt(6, 14);
    const freq = 0.04 + Math.random() * 0.06;
    const phase = Math.random() * Math.PI * 2;
    const yBase = randInt(12, HEIGHT - 12);
    for (let x = 0; x < WIDTH; x++) {
      const y = Math.round(yBase + amp * Math.sin(x * freq + phase));
      setPixel(x, y, r, g, b);
      setPixel(x, y + 1, r, g, b);
    }
  }

  // 噪点（中灰为主，避免深色噪点与字符混在一起）
  for (let i = 0; i < 320; i++) {
    const v = randInt(110, 210);
    setPixel(randInt(0, WIDTH - 1), randInt(0, HEIGHT - 1), v, v, v);
  }

  return {
    base64: encodePng(WIDTH, HEIGHT, pixels).toString('base64'),
    mime: 'image/png',
    width: WIDTH,
    height: HEIGHT,
  };
}

/**
 * 生成指定长度的随机验证码文本
 * 答案属于服务端机密（可被复用于绕过发码），故用 crypto 而非 Math.random
 */
function randomText(length) {
  let out = '';
  for (let i = 0; i < length; i++) {
    out += CHARSET[crypto.randomInt(0, CHARSET.length)];
  }
  return out;
}

module.exports = { render, randomText, CHARSET, WIDTH, HEIGHT };
