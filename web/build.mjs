import { createHash } from 'node:crypto'
import { mkdir, readFile, writeFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'

process.chdir(fileURLToPath(new URL('.', import.meta.url)))
const files = [
  'index.html',
  'app.js',
  'keys.js',
  'update.js',
  'devices.mjs',
  'vendor/qrcode.mjs',
  'vendor/qrcode-license.txt',
  'share.mjs',
  'style.css',
  'manifest.webmanifest',
  'icons.svg',
  'icon.svg',
  'icon-192.png',
  'icon-512.png',
  'manrope-latin-wght-normal.woff2',
  'manrope-cyrillic-wght-normal.woff2',
  'lucide-license.txt',
  'manrope-license.txt',
]
await mkdir('dist/vendor', { recursive: true })
const hash = createHash('sha256')
for (const name of files) {
  const data = await readFile(name)
  hash.update(name).update(data)
  await writeFile('dist/' + name, data)
}
const worker = await readFile('sw.js', 'utf8')
const urls = files.map((name) => (name === 'index.html' ? '/' : '/' + name))
await writeFile(
  'dist/sw.js',
  worker
    .replace('__VERSION__', hash.update(worker).digest('hex').slice(0, 16))
    .replace('__FILES__', JSON.stringify(urls)),
)
