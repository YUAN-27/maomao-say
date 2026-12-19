// The pinned engine exports only speak/render publicly. Reuse its actual planner
// and scheduler so punctuation, jitter and glyph timing are identical.
import { plan } from '../node_modules/gibberish-voice/dist/plan.js'
import { resolveVoice } from '../node_modules/gibberish-voice/dist/voice.js'
import { schedule } from '../node_modules/gibberish-voice/dist/synth.js'

export const voices = [
  { name: '可爱', pitch: 290, size: 0.72, melody: 0.78, rate: 1, breathiness: 0.12 },
  { name: '低沉', pitch: 95, size: 1.22, melody: 0.38, rate: 0.9, roughness: 0.4 },
  { name: '忧郁', pitch: 163, size: 0.93, melody: 0.32, rate: 0.78, breathiness: 0.44, shakiness: 0.24 },
  { name: '活泼', pitch: 245, size: 0.82, melody: 1, rate: 1.3, mouth: 1 },
  { name: '机械', pitch: 138, size: 1.05, melody: 0, rate: 1.12, breathiness: 0, roughness: 0 },
  { name: '像素游戏', pitch: 460, size: 0.55, melody: 0.7, rate: 1.55, mouth: 0.55 },
]
export const looks = [
  ['经典漫画', '#ffffff', '#24242b', 3, 46, 0],
  ['手绘', '#fff9e8', '#332c28', 3, 52, 0],
  ['白色立体', '#ffffff', '#e3e5ef', 1, 38, 15],
  ['3D 柔光', '#ffdaee', '#fff5fc', 2, 60, 15],
  ['像素风', '#ffffff', '#24242b', 4, 14, 0],
  ['透明玻璃', '#c5e3ff', '#ffffff', 2, 40, 7],
  ['极简线条', '#ffffff', '#343743', 1, 12, 0],
  ['云朵', '#ffffff', '#373546', 3, 45, 2],
  ['思考', '#ffffff', '#30303b', 3, 60, 0],
] as const
export function look(style: number) {
  const [, fill, stroke, border, radius, shadow] = looks[style]!
  return {
    style,
    fill: String(fill),
    stroke: String(stroke),
    border: Number(border),
    radius: Number(radius),
    shadow: Number(shadow),
  }
}
export function line(text = '你好呀！') {
  return {
    text,
    x: 0.29,
    y: 0.235,
    w: 0.39,
    h: 0.18,
    rotation: 0,
    ...look(0),
    opacity: 1,
    tail: '右下',
    font: 'Microsoft YaHei',
    bold: true,
    size: 42,
    spacing: 1,
    leading: 1.3,
    align: 'center',
    color: '#20212a',
    voice: 0,
    pitch: 290,
    rate: 1,
    volume: 0.8,
    melody: 0.78,
    seed: 42,
    gap: 0.8,
    pop: true,
    float: false,
    fade: false,
  }
}
export type Line = ReturnType<typeof line>
export function project() {
  return {
    title: '小白的夏天',
    image: null as Blob | null,
    ratio: '16:9',
    bg: '#f2f1f9',
    x: 0.5,
    y: 0.5,
    zoom: 1,
    rotation: 0,
    breathe: false,
    shake: false,
    grain: false,
    glow: false,
    muted: false,
    lines: [line('今天的海风好舒服呀！')],
  }
}
export type Project = ReturnType<typeof project>
export function dimensions(p: Project, image: { width: number; height: number }, short = 720) {
  const [w, h] = p.ratio.split(':').map(Number)
  const ratio = w / h || image.width / image.height
  const even = (n: number) => Math.max(2, Math.round(n / 2) * 2)
  const unit = Math.min(short, 4096 / Math.max(ratio, 1 / ratio))
  return { width: even(unit * Math.max(1, ratio)), height: even(unit * Math.max(1, 1 / ratio)) }
}

const punctuation: Record<string, string> = {
  '，': ',',
  '。': '.',
  '！': '!',
  '？': '?',
  '：': ':',
  '、': ',',
  '；': ';',
}
export function timeline(lines: Line[]) {
  let duration = 0
  const clips = lines.map((l, index) => {
    const text = l.text.replace(/[，。！？：、；]/g, (c) => punctuation[c])
    const voice = resolveVoice({
      ...voices[l.voice],
      pitch: l.pitch,
      rate: l.rate,
      volume: l.volume,
      melody: l.melody,
      seed: l.seed,
    })
    const score = plan(text, voice)
    const start = duration
    duration += Math.max(0.35, score.duration + 0.1) + l.gap
    return { text, voice, start, end: duration, score, index }
  })
  return { clips, duration: duration || 2 }
}
export type Timeline = ReturnType<typeof timeline>
export function at(t: Timeline, time: number) {
  const clip = t.clips.find((c) => time < c.end) ?? t.clips.at(-1)
  if (!clip) return { index: -1, count: 0, elapsed: 0, left: 0 }
  const elapsed = time - clip.start
  const next = clip.score.charTimes.findIndex((mark) => mark > elapsed)
  return { index: clip.index, count: next < 0 ? clip.text.length : next, elapsed, left: clip.end - time }
}
export async function soundtrack(t: Timeline, muted: boolean) {
  const context = new OfflineAudioContext(1, Math.ceil(t.duration * 48000), 48000)
  if (!muted)
    for (const c of t.clips) {
      if (c.text.trim()) schedule(c.score, c.voice, c.text, { context, when: c.start })
    }
  return context.startRendering()
}
