<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, shallowRef, watch, toRaw, nextTick } from 'vue'
import { useElementSize, useManualRefHistory, useEventListener, useDark, useMediaQuery } from '@vueuse/core'
import { get, set } from 'idb-keyval'
import {
  Download,
  Undo2,
  Redo2,
  Moon,
  Sun,
  Plus,
  Trash2,
  Play,
  RotateCcw,
  Volume2,
  Image as ImageIcon,
  MessageCircleMore,
  Type,
  AudioLines,
  Sparkles,
  Check,
  Copy,
  Upload,
  X,
  Pencil,
  HardDrive,
  AlignLeft,
  AlignCenter,
  AlignRight,
  ArrowLeft,
  ArrowRight,
  Dice5,
  Minus,
  Maximize,
  Ratio,
  Settings2,
} from '@lucide/vue'
import Slider from './Slider.vue'
import Timeline from './Timeline.vue'
import {
  project,
  line,
  look,
  looks,
  voices,
  timeline,
  at,
  soundtrack,
  dimensions,
  type Project,
} from './project'
import { scene, outline } from './scene'
import { encode } from './export'

const p = ref(project())
const copy = (v: Project) => ({ ...toRaw(v), lines: structuredClone(toRaw(v.lines)) })
const { commit, undo, redo, canUndo, canRedo, clear } = useManualRefHistory(p, { clone: copy, capacity: 30 })
const dark = useDark({
  selector: 'html',
  attribute: 'class',
  valueDark: 'dark',
  valueLight: 'light',
  initialValue: 'light',
})
const mobile = useMediaQuery('(max-width: 900px)')
const sheet = ref(false),
  zoom = ref(1),
  handles = ref(false)
let detach: (() => void) | undefined
const tools = [ImageIcon, MessageCircleMore, Type, AudioLines, Sparkles]
const labels = ['图片', '气泡', '文字', '声音', '动画']
const tool = ref(1),
  selected = ref(0)
const l = computed(() => p.value.lines[selected.value])
const time = ref(0),
  playing = ref(false),
  preview = ref(false),
  loading = ref(false)
const t = computed(() => timeline(p.value.lines))
const pcm = shallowRef<AudioBuffer>()
let audioJob: Promise<AudioBuffer> | undefined
function mix() {
  if (t.value.duration > 180) throw Error('请把视频缩短至 3 分钟以内')
  return (audioJob ??= soundtrack(t.value, p.value.muted))
}
watch(
  [t, () => p.value.muted],
  (_, __, onCleanup) => {
    pcm.value = audioJob = undefined
    let active = true
    const id = setTimeout(async () => {
      try {
        const data = await mix()
        if (active) pcm.value = data
      } catch (e) {
        if (active) notify(e)
      }
    }, 180)
    onCleanup(() => {
      active = false
      clearTimeout(id)
    })
  },
  { immediate: true },
)
const host = ref<HTMLDivElement>(),
  area = ref<HTMLDivElement>(),
  file = ref<HTMLInputElement>()
const image = shallowRef<HTMLImageElement>()
const { width: aw, height: ah } = useElementSize(area)
const dims = computed(() => dimensions(p.value, image.value ?? { width: 16, height: 9 }))
const scale = computed(() => Math.min(aw.value / dims.value.width, ah.value / dims.value.height) * zoom.value)
function selectTool(i: number) {
  sheet.value = false
  tool.value = i
  handles.value = false
  edit()
}
function move(delta: number) {
  const i = selected.value
  const [item] = p.value.lines.splice(i, 1)
  p.value.lines.splice(i + delta, 0, item)
  selected.value = i + delta
}
function swapLook(i: number) {
  if (!l.value) add()
  Object.assign(l.value, look(i))
}
const panel = ref<HTMLDialogElement>()
const settings = ref({ format: 'mp4', size: 720, fps: 30 })
const targetSize = computed(() => {
  if (!image.value) return dims.value
  const { size, format } = settings.value
  if (format === 'png' && !size) {
    const ratio = dims.value.width / dims.value.height
    const h =
      p.value.ratio === '原始' ? image.value.height : Math.min(image.value.height, image.value.width / ratio)
    const w = p.value.ratio === '原始' ? image.value.width : h * ratio
    const scale = Math.min(1, 4096 / Math.max(w, h))
    return { width: Math.max(1, Math.round(w * scale)), height: Math.max(1, Math.round(h * scale)) }
  }
  return dimensions(p.value, image.value, size || 720)
})
const progress = ref(-1),
  note = ref(''),
  saved = ref(false)
let view: ReturnType<typeof scene> | undefined,
  ctx: AudioContext | undefined,
  source: AudioBufferSourceNode | undefined
let frame = 0,
  session = 0,
  toast: number,
  controller: AbortController | undefined
function notify(s: unknown) {
  note.value = String(s)
  clearTimeout(toast)
  toast = window.setTimeout(() => (note.value = ''), 4500)
}
function stop() {
  session++
  source?.stop()
  source?.disconnect()
  source = undefined
  cancelAnimationFrame(frame)
  playing.value = loading.value = false
}
function draw() {
  if (preview.value && detach) {
    detach()
    detach = undefined
  }
  view?.draw(t.value, time.value, preview.value ? undefined : selected.value)
}
function rebuild() {
  if (!image.value || !host.value) return
  detach?.()
  if (view?.matches(p.value, image.value, dims.value)) view.refresh()
  else {
    view?.stage.destroy()
    view = scene(host.value, p.value, image.value)
  }
  draw()
  detach = view.controls(
    selected.value,
    (isImage) => {
      handles.value = !isImage
      if (isImage) tool.value = 0
      else if (!tool.value) tool.value = 1
      sheet.value = !isImage
    },
    handles.value && tool.value !== 0,
  )
}
function edit(i = selected.value) {
  stop()
  selected.value = Math.max(0, Math.min(i, p.value.lines.length - 1))
  preview.value = false
  time.value = t.value.clips[selected.value]?.start ?? 0
  rebuild()
}
function seek(n: number) {
  stop()
  preview.value = true
  time.value = n
  selected.value = Math.max(0, at(t.value, n).index)
  draw()
}
async function play(restart = false, solo = false) {
  if (playing.value && !restart && !solo) return stop()
  stop()
  const id = session
  try {
    loading.value = true
    ctx ??= new AudioContext()
    await ctx.resume()
    const track = t.value
    const buffer = await mix()
    if (id !== session) return
    const clip = track.clips[selected.value]
    const end = solo ? clip.end : track.duration
    const from = solo ? clip.start : restart || time.value >= end - 0.001 ? 0 : time.value
    const start = ctx.currentTime
    source = ctx.createBufferSource()
    source.buffer = buffer
    source.connect(ctx.destination)
    source.start(start, from, end - from)
    playing.value = preview.value = true
    loading.value = false
    function tick() {
      time.value = Math.min(end, from + ctx!.currentTime - start)
      if (!solo) selected.value = Math.max(0, at(track, time.value).index)
      draw()
      if (time.value < end) frame = requestAnimationFrame(tick)
      else if (solo) edit()
      else stop()
    }
    tick()
  } catch (e) {
    stop()
    notify(e)
  }
}
async function load(blob: Blob | null) {
  const img = new Image()
  img.src = blob ? URL.createObjectURL(blob) : './breeze.png'
  try {
    await img.decode()
    return img
  } finally {
    if (blob) URL.revokeObjectURL(img.src)
  }
}
async function upload(blob?: File) {
  if (!blob || progress.value >= 0) return
  try {
    if (!/^image\/(png|jpeg|webp)$/.test(blob.type)) throw Error('请选择 PNG、JPEG 或 WebP 图片')
    const img = await load(blob)
    handles.value = false
    image.value = img
    sheet.value = false
    zoom.value = 1
    Object.assign(p.value, { image: blob, x: 0.5, y: 0.5, zoom: 1, rotation: 0, ratio: '原始' })
    tool.value = 0
  } catch {
    notify('图片无法读取，请选择有效的 PNG、JPEG 或 WebP')
  } finally {
    if (file.value) file.value.value = ''
  }
}
function add(duplicate = false) {
  const lines = p.value.lines
  if (lines.length >= 24) return notify('最多可添加 24 段台词')
  lines.splice(selected.value + 1, 0, duplicate ? structuredClone(toRaw(l.value)) : line())
  selected.value = lines.length === 1 ? 0 : selected.value + 1
  tool.value = 1
  sheet.value = true
  handles.value = true
}
function showProperties(index = selected.value) {
  sheet.value = true
  edit(index)
}
function openExport() {
  stop()
  note.value = ''
  panel.value?.showModal()
}
function closeExport() {
  controller?.abort()
  panel.value?.close()
}
function setVoice(index: number) {
  l.value.voice = index
  chooseVoice()
}
function chooseVoice() {
  const v = voices[l.value.voice]!
  Object.assign(l.value, { pitch: v.pitch, rate: v.rate, melody: v.melody })
}
useEventListener(window, 'keydown', (e) => {
  if (panel.value?.open || (e.target as HTMLElement)?.matches('textarea,input,select,[contenteditable]'))
    return
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'z') {
    e.preventDefault()
    e.shiftKey ? redo() : undo()
  }
  if (e.code === 'Space' && !(e.target as HTMLElement)?.matches('button')) {
    e.preventDefault()
    play()
  }
  if (e.key === 'Escape') {
    handles.value = false
    edit()
  }
})
async function save() {
  if (!image.value || !view || progress.value >= 0) return
  stop()
  const png = settings.value.format === 'png'
  const job = (controller = new AbortController())
  progress.value = 0
  try {
    let blob: Blob, ext: string
    if (png) {
      const output = scene(document.createElement('div'), p.value, image.value, targetSize.value)
      try {
        output.draw(t.value, time.value, preview.value ? undefined : selected.value)
        blob = await new Promise<Blob>((resolve, reject) =>
          output.canvas.toBlob((b) => (b ? resolve(b) : reject(Error('无法生成 PNG')))),
        )
      } finally {
        output.stage.destroy()
      }
      ext = 'png'
    } else {
      const track = t.value
      const audio = await mix()
      const result = await encode(
        p.value,
        image.value,
        track,
        audio,
        settings.value,
        (n) => (progress.value = n),
        job.signal,
      )
      ext = result.ext
      blob = new Blob([result.bytes], { type: 'video/' + ext })
    }
    job.signal.throwIfAborted()
    const a = document.createElement('a')
    a.download = (p.value.title || '我的对话') + '.' + ext
    a.href = URL.createObjectURL(blob)
    a.click()
    setTimeout(() => URL.revokeObjectURL(a.href), 30000)
    panel.value?.close()
    notify((ext === settings.value.format ? '已生成 ' : '当前环境不支持 MP4，已生成 ') + ext.toUpperCase())
  } catch (e) {
    if (!job.signal.aborted) notify(e)
  } finally {
    progress.value = -1
  }
}
let ready = false,
  sliding = false,
  revision = 0
function beginSlide(e: Event) {
  if ((e.target as HTMLInputElement).type === 'range') sliding = true
}
function endSlide() {
  if (!sliding) return
  sliding = false
  commit()
  persist()
}
async function persist() {
  const id = ++revision
  saved.value = false
  try {
    await set(key, toRaw(p.value))
    if (id === revision) saved.value = true
  } catch {
    notify('本地草稿保存失败，请检查存储空间')
  }
}
const key = 'puff-v1'
watch(
  p,
  async (v, old) => {
    if (!ready) return
    if (v === old && !sliding) commit()
    if (v.image !== old.image) {
      const restored = await load(v.image)
      if (v !== p.value) return
      image.value = restored
    }
    edit()
    if (!sliding) persist()
  },
  { deep: true },
)
onMounted(async () => {
  try {
    const draft = await get<Project>(key).catch(() => {
      notify('无法访问本地草稿，仍可编辑和导出')
    })
    if (draft) {
      p.value = draft
      await nextTick()
      commit()
      clear()
      saved.value = true
    }
    image.value = await load(p.value.image)
    ready = true
    rebuild()
  } catch (e) {
    notify('无法载入草稿，已启用示例')
    p.value = project()
    image.value = await load(null)
    ready = true
    rebuild()
  }
})
useEventListener(window, 'paste', (e) => {
  if (e.clipboardData?.files.length) upload(e.clipboardData.files[0])
})
onUnmounted(() => {
  stop()
  clearTimeout(toast)
  view?.stage.destroy()
  ctx?.close()
  controller?.abort()
})
</script>

<template>
  <div class="studio" @dragover.prevent @drop.prevent="upload($event.dataTransfer?.files[0])">
    <header>
      <strong
        ><svg viewBox="0 0 32 32" aria-hidden="true">
          <rect width="32" height="32" rx="10" fill="currentColor" />
          <path fill="white" d="M6 15a10 9 0 1 1 10 9h-4L7 26l1-5Q6 18 6 15Z" />
          <circle cx="13" cy="15" r="1.65" fill="currentColor" />
          <circle cx="19" cy="15" r="1.65" fill="currentColor" /></svg
        ><span>泡泡片场</span></strong
      >
      <label class="name"
        ><input
          v-model="p.title"
          :style="{ width: Math.min(15, Math.max(4, p.title.length + 1)) + 'em' }"
          aria-label="项目名称"
          maxlength="48" /><Pencil
      /></label>
      <span v-if="saved" class="saved"><HardDrive />已保存到本地</span>
      <div class="spacer"></div>
      <button title="撤销" :disabled="!canUndo" @click="undo"><Undo2 /></button>
      <button title="重做" :disabled="!canRedo" @click="redo"><Redo2 /></button>
      <i class="divider"></i
      ><button title="切换主题" @click="dark = !dark"><Sun v-if="dark" /><Moon v-else /></button>
      <button class="primary" :disabled="!image" @click="openExport"><Download />导出</button>
    </header>
    <input
      ref="file"
      hidden
      type="file"
      accept="image/jpeg,image/png,image/webp"
      @change="upload(file?.files?.[0])"
    />
    <nav>
      <button
        v-for="(icon, i) in tools"
        :key="i"
        :class="{ active: i === tool && (!sheet || !mobile) }"
        @click="selectTool(i)"
      >
        <component :is="icon" />{{ labels[i] }}
      </button>
      <button v-if="mobile" :class="{ active: sheet }" @click="showProperties()"><Settings2 />属性</button>
    </nav>
    <aside v-show="!mobile || !sheet" @input.capture="beginSlide" @change="endSlide">
      <template v-if="tool === 1">
        <h3>气泡样式</h3>
        <div class="looks">
          <button
            v-for="(item, i) in looks"
            :key="i"
            :class="{ chosen: l?.style === i }"
            @click="swapLook(i)"
          >
            <span class="sample" :class="'type' + i">
              <svg viewBox="-10 -14 120 96" aria-hidden="true">
                <defs>
                  <linearGradient :id="'sw' + i" x2="0" y2="1">
                    <stop stop-color="#fff" />
                    <stop offset="1" :stop-color="i === 2 ? '#cdd0de' : item[1]" />
                  </linearGradient>
                </defs>
                <path
                  :d="outline(100, 56, { ...line(), ...look(i), radius: item[4] * 0.42 })"
                  :fill="[2, 3, 5].includes(i) ? 'url(#sw' + i + ')' : item[1]"
                  :stroke="item[2]"
                  :stroke-width="Math.max(2, item[3])"
                  stroke-linejoin="round"
                />
                <g v-if="i === 8" fill="white" stroke="#30303b" stroke-width="3">
                  <circle cx="66" cy="65" r="5" />
                  <circle cx="74" cy="76" r="3" />
                </g>
                <circle v-for="a in [35, 50, 65]" :key="a" :cx="a" cy="28" r="4" fill="#41414c" />
              </svg>
              <Check v-if="l?.style === i" class="check" /> </span
            >{{ item[0] }}
          </button>
        </div>
        <button class="wide add" @click="add()"><Plus />添加气泡</button>
      </template>
      <template v-else-if="tool === 0">
        <h3>图片裁剪</h3>
        <button class="wide drop" @click="file?.click()">
          <Upload />更换图片<small>支持拖放或粘贴</small>
        </button>
        <p>拖动图片调整取景，画布边缘会裁去多余部分。</p>
        <Slider label="缩放" v-model="p.zoom" :min="0.1" :max="4" :step="0.01" percent />
        <Slider label="旋转" v-model="p.rotation" :min="-180" :max="180" unit="°" />
        <label>背景色<input type="color" v-model="p.bg" /></label>
        <button class="wide subtle" @click="Object.assign(p, { x: 0.5, y: 0.5, zoom: 1, rotation: 0 })">
          <RotateCcw />重置取景
        </button>
      </template>
      <template v-else-if="tool === 3 && l">
        <h3>角色声音</h3>
        <div class="presets">
          <button v-for="(v, i) of voices" :key="i" :class="{ active: i === l.voice }" @click="setVoice(i)">
            {{ v.name }}
          </button>
        </div>
        <Slider label="音高" v-model="l.pitch" :min="60" :max="600" unit=" Hz" />
        <Slider label="语速" v-model="l.rate" :min="0.5" :max="2" :step="0.05" unit="×" />
        <Slider label="音量" v-model="l.volume" :max="1" :step="0.01" percent />
        <Slider label="语调" v-model="l.melody" :max="1" :step="0.01" percent />
        <button class="wide subtle" @click="l.seed++"><Dice5 />换一种语气</button>
        <button class="wide add" @click="play(false, true)"><Volume2 />试听当前台词</button>
      </template>
      <template v-else-if="tool === 2 && l">
        <h3>文字排版</h3>
        <label
          >字体<select v-model="l.font">
            <option value="Microsoft YaHei">系统黑体</option>
            <option value="SimSun,serif">宋体</option>
            <option value="KaiTi,serif">楷体</option>
            <option value="monospace">等宽字体</option>
          </select></label
        >
        <Slider label="字号" v-model="l.size" :min="12" :max="120" unit=" px" />
        <Slider label="字距" v-model="l.spacing" :max="20" unit=" px" />
        <Slider label="行高" v-model="l.leading" :min="1" :max="2" :step="0.05" unit="×" />
        <label>加粗<input type="checkbox" v-model="l.bold" /></label>
        <label>文字颜色<input type="color" v-model="l.color" /></label>
        <div class="row">
          <button
            v-for="(icon, key) of { left: AlignLeft, center: AlignCenter, right: AlignRight }"
            :key="key"
            :class="{ active: l.align === key }"
            :title="{ left: '左对齐', center: '居中', right: '右对齐' }[key]"
            @click="l.align = key"
          >
            <component :is="icon" />
          </button>
        </div>
        <p>根据气泡空间自动换行，空间不足时缩小字号。</p>
      </template>
      <template v-else-if="tool === 4">
        <h3>画面效果</h3>
        <label
          v-for="(name, k) in { breathe: '呼吸缩放', shake: '轻微抖动', grain: '胶片颗粒', glow: '柔光' }"
          :key="k"
          >{{ name }}<input type="checkbox" v-model="p[k]"
        /></label>
        <template v-if="l"
          ><h4>气泡动画</h4>
          <label v-for="(name, k) in { pop: '气泡弹出', float: '轻微浮动', fade: '淡入淡出' }" :key="k"
            >{{ name }}<input type="checkbox" v-model="l[k]"
          /></label>
        </template>
        <button class="wide add" @click="play(true)"><Play />播放预览</button>
      </template>
      <button v-else @click="add()">添加气泡</button>
    </aside>
    <main>
      <div class="toolbar">
        <button @click="file?.click()"><Upload />上传图片</button>
        <label
          ><Ratio /><select aria-label="画布比例" v-model="p.ratio" @change="zoom = 1">
            <option v-for="r in ['原始', '1:1', '4:3', '16:9', '9:16']" :key="r">{{ r }}</option>
          </select></label
        >
        <div class="spacer"></div>
        <div class="zoom row">
          <button title="缩小预览" :disabled="zoom <= 0.5" @click="zoom -= 0.25"><Minus /></button>
          <button title="适应画布" @click="zoom = 1">{{ Math.round(zoom * 100) }}%</button>
          <button title="放大预览" :disabled="zoom >= 3" @click="zoom += 0.25"><Plus /></button>
          <i class="divider"></i><button title="还原预览大小" @click="zoom = 1"><Maximize /></button>
        </div>
      </div>
      <div class="area" ref="area">
        <div class="paper" :style="{ width: dims.width * scale + 'px', height: dims.height * scale + 'px' }">
          <div
            ref="host"
            :style="{ transform: 'scale(' + scale + ')', transformOrigin: '0 0' }"
            @pointerdown.capture="preview && edit(at(t, time).index)"
          ></div>
        </div>
      </div>
    </main>
    <section class="props" v-show="!mobile || sheet" @input.capture="beginSlide" @change="endSlide">
      <template v-if="l">
        <div class="row heading">
          <h3>气泡属性</h3>
          <div class="spacer"></div>
          <button title="复制气泡" @click="add(true)"><Copy /></button
          ><button title="删除气泡" @click="p.lines.splice(selected, 1)"><Trash2 /></button>
        </div>
        <h4>台词</h4>
        <div class="script">
          <textarea
            v-model="l.text"
            maxlength="200"
            placeholder="输入角色台词…"
            @focus="preview && edit()"
          ></textarea>
          <small>{{ l.text.length }} / 200</small>
        </div>
        <h4>角色声音</h4>
        <div class="row voice">
          <label
            ><AudioLines /><select aria-label="角色声音" v-model.number="l.voice" @change="chooseVoice">
              <option v-for="(v, i) in voices" :key="i" :value="i">{{ v.name }}</option>
            </select></label
          >
          <button @click="play(false, true)"><Volume2 />试听</button>
        </div>
        <div class="row subhead">
          <h3>外观</h3>
          <div class="spacer"></div>
          <button title="重置外观" @click="Object.assign(l, look(l.style), { opacity: 1, tail: '右下' })">
            <RotateCcw />
          </button>
        </div>
        <div class="colors">
          <label
            >填充<span><input type="color" v-model="l.fill" />{{ l.fill.toUpperCase() }}</span></label
          >
          <label
            >描边<span><input type="color" v-model="l.stroke" />{{ l.stroke.toUpperCase() }}</span></label
          >
        </div>
        <Slider label="不透明度" v-model="l.opacity" :max="1" :step="0.01" percent />
        <Slider label="圆角" v-model="l.radius" :max="120" unit=" px" />
        <Slider label="描边宽度" v-model="l.border" :max="12" unit=" px" />
        <Slider label="阴影" v-model="l.shadow" :max="40" unit=" px" />
        <label
          >尾巴方向<select v-model="l.tail">
            <option v-for="v in ['左上', '右上', '左下', '右下', '无']" :key="v">{{ v }}</option>
          </select></label
        >
        <h3 class="subhead">位置与时间</h3>
        <Slider label="旋转" v-model="l.rotation" :min="-180" :max="180" unit="°" />
        <Slider label="句后停顿" v-model="l.gap" :max="5" :step="0.1" unit=" s" />
        <div class="row">
          <button class="subtle" @click="Object.assign(l, { x: 0.5, y: 0.25, rotation: 0, w: 0.5, h: 0.2 })">
            重置位置
          </button>
          <div class="spacer"></div>
          <button title="台词前移" :disabled="!selected" @click="move(-1)"><ArrowLeft /></button>
          <button title="台词后移" :disabled="selected === p.lines.length - 1" @click="move(1)">
            <ArrowRight />
          </button>
        </div>
      </template>
      <button v-else @click="add()">添加气泡</button>
    </section>
    <Timeline
      :track="t"
      :project="p"
      :time="time"
      :index="preview ? at(t, time).index : selected"
      :pcm="pcm"
      :playing="playing"
      :loading="loading"
      @select="showProperties"
      @play="play"
      @add="add()"
      @mute="p.muted = !p.muted"
      @seek="seek"
    />
    <dialog ref="panel" @cancel="controller?.abort()">
      <div class="row">
        <h3>导出作品</h3>
        <div class="spacer"></div>
        <button title="关闭" @click="closeExport">
          <X />
        </button>
      </div>
      <fieldset :disabled="progress >= 0">
        <label
          >格式<select v-model="settings.format" @change="settings.size ||= 720">
            <option value="mp4">MP4</option>
            <option value="webm">WebM</option>
            <option value="png">PNG 当前画面</option>
          </select></label
        >
        <label
          >清晰度<select v-model.number="settings.size">
            <option :value="720">720P</option>
            <option :value="1080">1080P</option>
            <option v-if="settings.format === 'png'" :value="0">原图取景</option>
          </select></label
        >
        <template v-if="settings.format !== 'png'">
          <label
            >帧率<select v-model.number="settings.fps">
              <option :value="24">24 FPS</option>
              <option :value="30">30 FPS</option>
            </select></label
          >
          <p v-if="settings.format === 'mp4'">浏览器不支持 MP4 时将自动改用 WebM。</p>
        </template>
        <p>
          {{ targetSize.width }} × {{ targetSize.height }} px
          <template v-if="settings.format !== 'png'">
            · {{ t.duration.toFixed(2) }} 秒 · {{ p.muted ? '静音' : '含音轨' }}</template
          >
        </p>
        <button class="primary wide" @click="save">
          {{ progress >= 0 ? '正在导出 ' + progress + '%' : '开始导出' }}
        </button>
      </fieldset>
      <p v-if="note">{{ note }}</p>
    </dialog>
    <div v-if="note" class="toast" role="status">{{ note }}</div>
  </div>
</template>
