// Regenerate from a local unpacked pinyin-pro@3.29.5 npm archive.
import {writeFileSync, copyFileSync} from 'node:fs'
import {pinyin} from '../../.test-output/package/dist/esm/index.mjs'
const rows=[]
const add=text=>{
  const syllables=pinyin(text,{toneType:'num',type:'array'}).map(s=>s.replaceAll('ü','v'))
  if(syllables.length===text.length && syllables.every(s=>/^[a-z]+[0-5]$/.test(s)))rows.push(text+' '+syllables.join(' '))
}
for(let i=0x3400;i<=0x9fff;i++)add(String.fromCharCode(i))
for(let n=2;n<=5;n++){
  const {default:dict}=await import('../../.test-output/package/dist/esm/data/dict'+n+'.mjs')
  for(const word of Object.keys(dict))add(word)
}
writeFileSync('android/assets/reading.txt',rows.join('\n'))
copyFileSync('.test-output/package/LICENSE','android/assets/pinyin-pro.LICENSE')
console.log(rows.length,'dictionary entries')
