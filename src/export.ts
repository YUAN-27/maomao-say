import { scene } from './scene'
import type { Project, Timeline } from './project'

export async function encode(
  p: Project,
  img: HTMLImageElement,
  t: Timeline,
  sound: AudioBuffer,
  settings: { size: number; fps: number; format: string },
  progress: (n: number) => void,
  signal: AbortSignal,
) {
  signal.throwIfAborted()
  const worker = new Worker(new URL('./encode.worker.ts', import.meta.url), { type: 'module' })
  let stage: ReturnType<typeof scene>['stage'] | undefined
  try {
    const view = scene(document.createElement('div'), p, img, settings.size)
    stage = view.stage
    const { fps, format } = settings
    const pcm = sound.getChannelData(0).slice()
    const frames = Math.ceil(t.duration * fps)
    return await new Promise<{ bytes: ArrayBuffer; ext: string }>((resolve, reject) => {
      signal.addEventListener('abort', () => reject(signal.reason), { once: true })
      signal.throwIfAborted()
      worker.onerror = (e) => reject(Error(e.message || '编码 Worker 加载失败'))
      let i = 0
      worker.onmessage = async ({ data }) => {
        if (data.error) return reject(Error(data.error))
        if (data.bytes) return resolve(data)
        progress(Math.floor((i / frames) * 99))
        if (i >= frames) return worker.postMessage({ done: true })
        try {
          view.draw(t, i / fps)
          const bitmap = await createImageBitmap(view.canvas)
          if (signal.aborted) return bitmap.close()
          worker.postMessage({ bitmap, i: i++ }, [bitmap])
        } catch (e) {
          reject(e)
        }
      }
      worker.postMessage({ pcm, fps, format, width: view.canvas.width, height: view.canvas.height }, [
        pcm.buffer,
      ])
    })
  } finally {
    worker.terminate()
    stage?.destroy()
  }
}
