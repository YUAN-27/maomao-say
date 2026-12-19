import Konva from 'konva'
import { at, dimensions, type Line, type Project, type Timeline } from './project.ts'

// Frame dimensions already specify physical pixels, including on high-DPI phones.
Konva.pixelRatio = 1

export function outline(w: number, h: number, l: Line) {
  const r = Math.min(w * 0.4, h * 0.49, l.radius)
  const d = Math.min(w * 0.075, h * 0.29),
    x = Math.min(w * 0.7, w - r - d)
  const tail = l.tail === '无' || l.style === 8 ? '' : `L${x + d} ${h} l${d * 0.6} ${d * 1.18} L${x - d} ${h}`
  if (l.style === 4) {
    const k = r / 2
    const pixelTail = tail ? `H${x + d} v${d} h-${d} v-${d / 2} h-${d} V${h}` : ''
    return `M${r} 0 H${w - r} v${k}h${k}v${k}h${k} V${h - r} h-${k}v${k}h-${k}v${k} ${pixelTail} H${r}v-${k}h-${k}v-${k}H0 V${r}h${k}v-${k}h${k}Z`
  }
  if (l.style === 7) {
    const a = Math.min(r * 0.55, h * 0.2)
    return `M0 ${h / 2}Q${-a} 0 ${w * 0.18} 0 Q${w * 0.3} ${-a * 1.8} ${w * 0.46} 0 Q${w * 0.62} ${-a * 1.8} ${w * 0.78} 0 Q${w + a} 0 ${w} ${h / 2} Q${w + a} ${h} ${w * 0.8} ${h} ${tail} Q${w * 0.5} ${h + a} ${w * 0.33} ${h} Q${-a} ${h + a} 0 ${h / 2}Z`
  }
  const bend = l.style === 1 ? h * 0.09 : 0
  return `M${r} 0 Q${w * 0.61} ${-bend} ${w - r} 0 Q${w + bend} 0 ${w} ${r} V${h - r} Q${w} ${h} ${w - r} ${h} ${tail} Q${w * 0.43} ${h + bend} ${r} ${h} Q0 ${h} 0 ${h - r} V${r} Q${-bend} 0 ${r} 0Z`
}

function makeBubble(l: Line, w: number, h: number) {
  const group = new Konva.Group({ width: w, height: h, offsetX: w / 2, offsetY: h / 2, rotation: l.rotation })
  const shape = new Konva.Path({
    data: outline(w, h, l),
    fill: l.fill,
    stroke: l.stroke,
    strokeWidth: l.border,
    lineJoin: 'round',
    shadowColor: '#111224',
    shadowOpacity: 0.22,
    shadowBlur: l.shadow,
    shadowOffsetY: l.shadow * 0.48,
    shadowEnabled: l.shadow > 0,
    scaleX: l.tail.includes('左') ? -1 : 1,
    x: l.tail.includes('左') ? w : 0,
    scaleY: l.tail.includes('上') ? -1 : 1,
    y: l.tail.includes('上') ? h : 0,
  })
  if ([2, 3, 5].includes(l.style)) {
    const glass = l.style === 5
    shape.fillPriority('linear-gradient')
    shape.fillLinearGradientEndPoint({ x: w * 0.1, y: h })
    shape.fillLinearGradientColorStops([
      0,
      glass ? '#ffffffa8' : '#fff',
      0.42,
      l.fill + (glass ? '66' : ''),
      1,
      glass ? l.fill + '33' : l.style === 2 ? '#d7dbea' : l.fill,
    ])
  }
  if (l.style === 1)
    group.add(
      shape.clone({ x: shape.x() + 2.5, y: shape.y() - 3, rotation: 0.65, strokeWidth: l.border * 0.55 }),
    )
  group.add(shape)
  if (l.style === 8 && l.tail !== '无') {
    for (const i of [0, 1])
      group.add(
        new Konva.Circle({
          x: w * (l.tail.includes('左') ? 0.33 - i * 0.06 : 0.67 + i * 0.06),
          y: l.tail.includes('上') ? -h * (0.16 + i * 0.21) : h * (1.16 + i * 0.21),
          radius: h * (0.1 - 0.04 * i),
          fill: l.fill,
          stroke: l.stroke,
          strokeWidth: l.border,
        }),
      )
  }
  // Wrap once on the full line, then reveal the same glyph positions on every frame.
  const pad = Math.min(
    w * 0.25,
    Math.max(Math.min(h * 0.23, w * 0.09, 32), Math.min(l.radius, h * 0.5, w * 0.4) * 0.58, l.border + 4),
  )
  const inner = w - 2 * pad
  const opts = {
    fill: l.color,
    fontFamily: l.font + ', sans-serif',
    fontStyle: l.bold ? 'bold' : 'normal',
    lineHeight: l.leading,
    wrap: 'char',
  }
  const measure = new Konva.Text({ ...opts, width: inner, text: l.text })
  let size = Math.min(l.size, (h * 0.8) / l.leading)
  do {
    measure.fontSize(size)
    measure.letterSpacing(Math.min(l.spacing, size * 0.45))
    if (measure.height() <= h * 0.8 && measure.textWidth <= inner && measure.textArr.length) break
    size *= 0.92
  } while (size > 0.25)
  const body = new Konva.Group({
    listening: false,
    clipX: pad * 0.65,
    clipY: h * 0.08,
    clipWidth: w - pad * 1.3,
    clipHeight: h * 0.84,
  })
  group.add(body)
  let cursor = 0
  const rows = measure.textArr.map(({ text, width }, i) => {
    const start = l.text.indexOf(text, cursor)
    cursor = start + text.length
    const x = l.align === 'center' ? (w - width) / 2 : l.align === 'right' ? w - pad - width : pad
    const node = new Konva.Text({
      ...opts,
      x,
      y: (h - measure.height()) / 2 + i * size * l.leading,
      fontSize: size,
      letterSpacing: measure.letterSpacing(),
      text,
    })
    body.add(node)
    return { node, text, start }
  })
  measure.destroy()
  return {
    group,
    reveal: (count: number) => {
      for (const row of rows) row.node.text(row.text.slice(0, Math.max(0, count - row.start)))
    },
  }
}

export function scene(
  host: HTMLDivElement,
  p: Project,
  img: HTMLImageElement,
  short: number | { width: number; height: number } = 720,
) {
  const { width, height } = dimensions(p, img)
  const output = typeof short === 'number' ? dimensions(p, img, short) : short
  const stage = new Konva.Stage({ container: host, ...output })
  const layer = new Konva.Layer({ scaleX: output.width / width, scaleY: output.height / height })
  stage.add(layer)
  const bg = new Konva.Rect({ width, height, fill: p.bg, listening: false })
  const photo = new Konva.Image({
    image: img,
    offsetX: img.width / 2,
    offsetY: img.height / 2,
    rotation: p.rotation,
  })
  const cover = Math.max(width / img.width, height / img.height)
  layer.add(bg, photo)
  if (p.glow)
    layer.add(
      new Konva.Rect({
        width,
        height,
        fill: '#ffedcc',
        opacity: 0.38,
        globalCompositeOperation: 'soft-light',
        listening: false,
      }),
    )
  if (p.grain) {
    // A fixed, tiled noise texture keeps the same grain in previews and exports.
    const tile = document.createElement('canvas')
    tile.width = tile.height = 192
    const ctx = tile.getContext('2d')!
    const dots = ctx.createImageData(192, 192)
    let seed = 17
    for (let i = 0; i < dots.data.length; i += 4) {
      seed = (seed * 16807) % 2147483647
      dots.data.fill(seed % 256, i, i + 3)
      dots.data[i + 3] = 28
    }
    ctx.putImageData(dots, 0, 0)
    const grain = new Konva.Shape({
      listening: false,
      sceneFunc(ctx) {
        ctx.setAttr('fillStyle', ctx.createPattern(tile, 'repeat'))
        ctx.fillRect(0, 0, width, height)
      },
    })
    layer.add(grain)
  }
  let bubble: ReturnType<typeof makeBubble> | undefined
  let current = -2
  function refresh() {
    current = -2
    bg.fill(p.bg)
    photo.rotation(p.rotation)
    photo.off('pointerdown dragend transformend')
    layer.listening(true)
  }
  function draw(t: Timeline, time: number, edit?: number) {
    const { index, count, elapsed, left } = at(t, time)
    const i = edit ?? index
    const l = p.lines[i]
    const scale =
      cover * p.zoom * (p.breathe ? 1 + 0.006 * (1 - Math.cos(time * 2.8)) : 1) * (p.shake ? 1.007 : 1)
    photo.setAttrs({
      image: img,
      scaleX: scale,
      scaleY: scale,
      x: p.x * width + (p.shake ? Math.sin(time * 33) * 2 : 0),
      y: p.y * height + (p.shake ? Math.cos(time * 25) * 2 : 0),
    })
    if (i !== current) {
      bubble?.group.destroy()
      current = i
      bubble = l ? makeBubble(l, l.w * width, l.h * height) : undefined
      if (bubble) layer.add(bubble.group)
    }
    if (bubble && l) {
      const active = edit === undefined
      const pop = active && l.pop ? 1 - 0.14 * Math.exp(-elapsed * 13) * Math.cos(elapsed * 20) : 1
      const fade = active && l.fade ? Math.max(0, Math.min(1, elapsed * 7, left * 7)) : 1
      bubble.group.setAttrs({
        x: l.x * width,
        y: l.y * height + (l.float ? 4 * Math.sin(time * 4) : 0),
        scaleX: pop,
        scaleY: pop,
        opacity: fade * l.opacity,
      })
      bubble.reveal(active ? count : l.text.length)
    }
    layer.drawScene()
    return bubble?.group
  }
  function controls(index: number, onPick: (isImage: boolean) => void, show = false) {
    const l = p.lines[index]
    const handles = new Konva.Layer()
    const tr = new Konva.Transformer({
      borderStroke: '#7862ff',
      anchorStroke: '#7862ff',
      anchorFill: '#fff',
      anchorCornerRadius: 5,
      anchorSize: 15,
      anchorStrokeWidth: 2,
      borderStrokeWidth: 2,
      rotateAnchorOffset: 37,
      padding: 6,
      keepRatio: false,
      flipEnabled: false,
      ignoreStroke: true,
      rotationSnaps: [-90, 0, 90, 180],
      enabledAnchors: ['top-left', 'top-right', 'bottom-left', 'bottom-right', 'middle-left', 'middle-right'],
      boundBoxFunc: (old, b) =>
        b.width < 86 || b.height < 50 || b.width > width * 1.4 || b.height > height * 1.4 ? old : b,
    })
    handles.add(tr)
    stage.add(handles)
    const clamp = (n: number) => Math.max(0, Math.min(1, n))
    const bind = (node: Konva.Node, isImage: boolean) => {
      node.draggable(true)
      node.on('pointerdown', () => {
        tr.nodes(isImage ? [] : [node])
        onPick(isImage)
      })
      node.on('dragend transformend', () => {
        const attrs = { x: clamp(node.x() / width), y: clamp(node.y() / height) }
        node.position({ x: attrs.x * width, y: attrs.y * height })
        if (isImage) Object.assign(p, attrs)
        else
          Object.assign(l, attrs, {
            w: l.w * node.scaleX(),
            h: l.h * node.scaleY(),
            rotation: Math.round(node.rotation()),
          })
      })
    }
    bind(photo, true)
    if (bubble) {
      bind(bubble.group, false)
      if (show) tr.nodes([bubble.group])
    }
    layer.draw()
    return () => {
      tr.nodes([])
      handles.destroy()
      layer.listening(false)
    }
  }
  const effects = [p.grain, p.glow]
  const matches = (next: Project, image: HTMLImageElement, dims: { width: number; height: number }) =>
    next === p &&
    image === img &&
    dims.width === width &&
    dims.height === height &&
    p.grain === effects[0] &&
    p.glow === effects[1]
  return { stage, draw, controls, refresh, matches, canvas: layer.getNativeCanvasElement() }
}
