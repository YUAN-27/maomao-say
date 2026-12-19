import { readFileSync, readdirSync, writeFileSync } from 'node:fs'
const packages = JSON.parse(readFileSync('package-lock.json', 'utf8')).packages
let output = 'Puff Studio / Third-party notices\n\n'
for (const [path, pkg] of Object.entries(packages)) {
  if (!path || pkg.dev) continue
  const name = path.replace('node_modules/', '')
  const files = readdirSync(path).filter((s) => /^(licen[sc]e|notice|copying)(\.|$)/i.test(s))
  if (!files.length) throw Error('Missing license: ' + name)
  output += '\n--- ' + name + ' ' + pkg.version + ' / ' + pkg.license + ' ---\n'
  output += 'Source (unmodified npm release): ' + pkg.resolved + '\n\n'
  for (const file of files) output += readFileSync(path + '/' + file, 'utf8').trim() + '\n'
}
writeFileSync('public/THIRD_PARTY_NOTICES.txt', output)
