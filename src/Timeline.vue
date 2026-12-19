<script setup lang="ts">
import { computed } from 'vue'
import { Play, Pause, RotateCcw, Volume2, VolumeX, Plus, AudioLines, MessageCircleMore } from '@lucide/vue'
import type { Timeline, Project } from './project'
const props = defineProps<{
  track: Timeline
  project: Project
  playing: boolean
  loading: boolean
  time: number
  index: number
  pcm?: AudioBuffer
}>()
const emit = defineEmits<{
  play: [restart: boolean]
  select: [i: number]
  seek: [time: number]
  add: []
  mute: []
}>()
function clock(t: number) {
  const n = Math.round(t * 100)
  const two = (i: number) => String(i).padStart(2, '0')
  return two(Math.floor(n / 6000)) + ':' + two(Math.floor(n / 100) % 60) + '.' + two(n % 100)
}
const ticks = computed(() => {
  const d = props.track.duration
  const step = [0.25, 0.5, 1, 2, 5, 10, 15, 30, 60].find((n) => n >= d / 7) ?? Math.ceil(d / 7)
  return Array.from({ length: Math.ceil(d / step) }, (_, i) => i * step).filter((n) => n < d * 0.96)
})
const peaks = computed(() => {
  if (!props.pcm) return ''
  const samples = props.pcm.getChannelData(0)
  const n = 220,
    span = samples.length / n
  let path = ''
  for (let i = 0; i < n; i++) {
    let peak = 0
    for (let j = Math.floor(i * span); j < (i + 1) * span; j += Math.max(1, Math.floor(span / 600)))
      peak = Math.max(peak, Math.abs(samples[j] ?? 0))
    const h = Math.min(13, Math.sqrt(peak) * 17) + 0.6
    path += 'M' + (i * 4 + 2) + ' ' + (15 - h) + 'v' + h * 2
  }
  return path
})
</script>
<template>
  <footer>
    <div class="transport row">
      <button title="重新播放" @click="emit('play', true)"><RotateCcw /></button>
      <button
        class="primary play"
        :disabled="loading"
        :title="playing ? '暂停' : '播放'"
        @click="emit('play', false)"
      >
        <Pause v-if="playing" /><Play v-else />
      </button>
      <time
        >{{ clock(time) }} <span>/ &nbsp;{{ clock(track.duration) }}</span></time
      >
      <div class="spacer"></div>
      <button :title="project.muted ? '取消静音' : '静音'" @click="emit('mute')">
        <VolumeX v-if="project.muted" /><Volume2 v-else />
      </button>
      <button class="newClip" @click="emit('add')"><Plus />添加台词</button>
    </div>
    <div class="tracks">
      <div class="laneNames">
        <span><MessageCircleMore />对话</span><span><AudioLines />声音</span>
      </div>
      <div class="rail">
        <div class="ruler">
          <span v-for="n in ticks" :key="n" :style="{ left: (n / track.duration) * 100 + '%' }"
            >{{ n }}s</span
          >
          <input
            type="range"
            min="0"
            :max="track.duration"
            :value="time"
            step=".001"
            aria-label="时间轴"
            @input="emit('seek', Number(($event.target as HTMLInputElement).value))"
          />
        </div>
        <div class="clips">
          <button
            v-for="c in track.clips"
            :key="c.index"
            :class="{ selected: c.index === index }"
            :title="project.lines[c.index].text"
            :style="{ width: ((c.end - c.start) / track.duration) * 100 + '%' }"
            @click="emit('select', c.index)"
          >
            <span>{{ project.lines[c.index].text || '空台词' }}</span>
          </button>
        </div>
        <button
          class="wave"
          title="跳转到声音位置"
          @click="
            emit(
              'seek',
              (track.duration * $event.offsetX) / ($event.currentTarget as HTMLElement).clientWidth,
            )
          "
        >
          <svg preserveAspectRatio="none" viewBox="0 0 880 30">
            <path :d="peaks" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" />
          </svg>
        </button>
        <div class="head" :style="{ left: (time / track.duration) * 100 + '%' }"></div>
      </div>
    </div>
  </footer>
</template>
