import { test } from 'node:test'
import assert from 'node:assert/strict'
import { timeline, at, line, project, dimensions } from '../src/project.ts'

test('中文全角标点延迟下一音节，混排字符时间单调', () => {
  const marks = (s) => timeline([line(s)]).clips[0].score.charTimes
  const m = marks('你好，OK！再见。')
  assert.equal(m.length, 9)
  assert.ok(m.every((x, i) => Number.isFinite(x) && (!i || x >= m[i - 1])))
  assert.ok(marks('你。好')[2] - marks('你好')[1] > 0.2)
  assert.deepEqual(marks('你？好'), marks('你?好'))
})
test('逐字显示、变速、句间停顿和片段切换共用引擎时间', () => {
  const first = line('一起去海边吧！')
  const t = timeline([first, line('Go!')])
  const c = t.clips[0]
  assert.equal(at(t, 0).count, 0)
  assert.equal(at(t, c.score.charTimes[2]).count, 3)
  assert.equal(at(t, c.end - first.gap / 2).count, first.text.length)
  assert.equal(at(t, c.end).index, 1)
  assert.equal(at(t, t.duration).count, 3)
  assert.ok(timeline([{ ...first, rate: 2 }]).duration < c.end)
  assert.deepEqual(t, timeline([first, line('Go!')]))
})
test('无气泡、空字符和标点均可播放', () => {
  assert.equal(at(timeline([]), 0).index, -1)
  for (const s of ['', '？', '…', '  ']) assert.ok(timeline([line(s)]).duration > 0)
})
test('比例与偶数编码尺寸', () => {
  const p = project()
  for (const [ratio, width, height] of [
    ['原始', 1620, 1080],
    ['16:9', 1920, 1080],
    ['9:16', 1080, 1920],
    ['1:1', 1080, 1080],
    ['4:3', 1440, 1080],
  ]) {
    assert.deepEqual(dimensions({ ...p, ratio }, { width: 900, height: 600 }, 1080), { width, height })
  }
})
