import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readDevices, remember, remoteUrl, parseAddress } from './devices.mjs'

const bedroom = { name: 'ТВ 1', id: 'a', address: '192.168.1.15:8888' }
const lounge = { name: 'ТВ 2', id: 'b', address: '192.168.1.16:8888' }
const storage = (data) => ({ getItem: (key) => JSON.stringify(data[key] ?? null) })

test('перенос старого подключения и сохранение активного телевизора', () => {
  const old = readDevices(storage({ tv: bedroom }))
  assert.deepEqual(old.active, bedroom)
  const items = remember(old.items, lounge)
  assert.equal(items.length, 2)
  assert.deepEqual(readDevices(storage({ televisions: { items, active: 'a' } })).active, bedroom)
})
test('смена IP не создаёт дубликат и не стирает имя', () => {
  const next = remember([{ ...lounge, alias: 'Зал' }, bedroom], { ...lounge, address: '10.0.0.9:8888' })
  assert.equal(next.length, 2)
  assert.equal(next[0].alias, 'Зал')
  assert.equal(remoteUrl('https://example.org', next[0]), 'https://example.org/#tv=10.0.0.9:8888&id=b')
})
test('передаётся только частный IPv4 телевизора и порт 8888', () => {
  for (const address of ['127.0.0.1', '1.2.3.4', '192.168.1.15:5555', '10.0.0.256', '172.32.0.1'])
    assert.throws(() => parseAddress(address))
  assert.equal(parseAddress('http://172.31.0.2/'), '172.31.0.2:8888')
})
