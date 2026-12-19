import {
  BufferTarget,
  Output,
  Mp4OutputFormat,
  WebMOutputFormat,
  VideoSampleSource,
  VideoSample,
  AudioSampleSource,
  AudioSample,
  canEncodeVideo,
  canEncodeAudio,
} from 'mediabunny'

let output: Output<Mp4OutputFormat | WebMOutputFormat, BufferTarget>
let video: VideoSampleSource
let audio: AudioSampleSource
let fps: number
let mp4: boolean
let pcm: Float32Array
let cursor = 0
async function feedAudio(end: number) {
  end = Math.min(pcm.length, Math.ceil(end * 48000))
  if (cursor >= end) return
  const sample = new AudioSample({
    format: 'f32',
    data: pcm.subarray(cursor, end),
    sampleRate: 48000,
    numberOfChannels: 1,
    timestamp: cursor / 48000,
  })
  try {
    await audio.add(sample)
  } finally {
    sample.close()
  }
  cursor = end
}

self.onmessage = async ({ data }) => {
  try {
    if (data.pcm) {
      fps = data.fps
      pcm = data.pcm
      const dims = { width: data.width, height: data.height }
      const mono = { sampleRate: 48000, numberOfChannels: 1 }
      mp4 =
        data.format === 'mp4' && (await canEncodeVideo('avc', dims)) && (await canEncodeAudio('aac', mono))
      const codec = mp4 ? 'avc' : (await canEncodeVideo('vp9', dims)) ? 'vp9' : 'vp8'
      if (!mp4 && (!(await canEncodeVideo(codec, dims)) || !(await canEncodeAudio('opus', mono))))
        throw Error('当前浏览器缺少视频或音频编码器。请在 HTTPS 或 localhost 使用新版 Chrome / Edge。')
      output = new Output({
        format: mp4 ? new Mp4OutputFormat() : new WebMOutputFormat(),
        target: new BufferTarget(),
      })
      video = new VideoSampleSource({
        codec,
        bitrate: Math.min(dims.width, dims.height) >= 1080 ? 10e6 : 5e6,
      })
      audio = new AudioSampleSource({ codec: mp4 ? 'aac' : 'opus', bitrate: 96000 })
      output.addVideoTrack(video, { frameRate: fps })
      output.addAudioTrack(audio)
      await output.start()
    } else if (data.bitmap) {
      const sample = new VideoSample(data.bitmap, { timestamp: data.i / fps, duration: 1 / fps })
      try {
        await Promise.all([video.add(sample), feedAudio((data.i + 1) / fps)])
      } finally {
        sample.close()
        data.bitmap.close()
      }
    } else {
      await feedAudio(Infinity)
      video.close()
      audio.close()
      await output.finalize()
      const bytes = output.target.buffer!
      self.postMessage({ bytes, ext: mp4 ? 'mp4' : 'webm' }, { transfer: [bytes] })
      return
    }
    self.postMessage({ ready: true })
  } catch (e) {
    self.postMessage({ error: String(e) })
  }
}
