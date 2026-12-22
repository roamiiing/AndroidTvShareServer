import { test } from 'node:test'
import assert from 'node:assert/strict'
import { parseShare } from './share.mjs'

test('ссылка YouTube в подписи, время просмотра и плейлист', () => {
  for (const path of [
    'youtu.be/abCD123_4-5',
    'youtube.com/watch?v=abCD123_4-5',
    'm.youtube.com/shorts/abCD123_4-5',
    'youtube.com/live/abCD123_4-5',
    'youtube-nocookie.com/embed/abCD123_4-5',
  ]) {
    const result = parseShare('', 'Посмотри «https://' + path + '». Поделиться')
    assert.equal(result.pkg, 'org.smarttube.stable')
    assert.equal(result.data, 'https://www.youtube.com/watch?v=abCD123_4-5')
  }
  assert.equal(
    parseShare('(youtu.be/abCD123_4-5?t=37&list=PL12).').data,
    'https://www.youtube.com/watch?v=abCD123_4-5&t=37&list=PL12',
  )
  assert.equal(
    parseShare('https://music.youtube.com/playlist?list=PL1').data,
    'https://www.youtube.com/playlist?list=PL1',
  )
})
test('музыка и Rutube сохраняют путь и параметры', () => {
  const track = parseShare(
    null,
    'Слушай на Яндекс Музыке\nhttps://music.yandex.ru/album/1/track/2?utm=abc, вот!',
  )
  assert.equal(track.pkg, 'ru.kinopoisk.tv')
  assert.equal(track.data, 'kpatv://music/album/1/track/2?utm=abc')
  const clip = parseShare('https://example.org', 'Видео: https://rutube.ru/video/private/abc/?p=test.')
  assert.equal(clip.pkg, 'ru.rutube.app')
  assert.equal(clip.data, 'rutube://rutube.ru/video/private/abc/?p=test')
})
test('незнакомые домены и текст не запускают приложение автоматически', () => {
  assert.equal(parseShare('только название'), null)
  for (const url of [
    'https://youtube.com.example.org/video',
    'https://evil.org/youtu.be/abCD123_4-5',
    'https://evil.org/?next=https://rutube.ru/video/1',
    'https://music.yandex.ru@evil.org/track/2',
  ]) {
    assert.equal(parseShare(url)?.pkg, undefined)
  }
})
