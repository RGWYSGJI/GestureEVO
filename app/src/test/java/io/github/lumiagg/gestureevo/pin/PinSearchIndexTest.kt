package io.github.lumiagg.gestureevo.pin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PinSearchIndexTest {

    @Test
    fun `text prefix outranks text contains`() {
        val index = PinSearchIndex("weixin hello", "weixinhello", "wh")

        assertEquals(4, index.score("wei"))
        assertEquals(3, index.score("hello"))
    }

    @Test
    fun `pinyin and initials match when text does not`() {
        val index = PinSearchIndex("你好世界", "nihaoshijie", "nhsj")

        assertEquals(2, index.score("nihao"))
        assertEquals(1, index.score("shijie"))
        assertEquals(1, index.score("nh"))
    }

    @Test
    fun `single letter initials never match`() {
        val index = PinSearchIndex("你好世界", "nihaoshijie", "x")

        assertEquals(0, index.score("x"))
    }

    @Test
    fun `empty query never matches`() {
        val index = PinSearchIndex("weixin hello", "weixinhello", "wh")

        assertEquals(0, index.score(""))
    }

    @Test
    fun `english matching ignores case`() {
        val index = PinSearchIndex("hello world", "helloworld", "hw")

        assertEquals(4, index.score(PinSearchIndex.normalizeQuery("HELLO")))
        assertEquals(3, index.score(PinSearchIndex.normalizeQuery("World")))
    }

    @Test
    fun `image and blank pins have no index`() {
        assertNull(PinSearchIndex.from(PinPoolItem(id = "image", type = PinType.IMAGE)))
        assertNull(
            PinSearchIndex.from(
                PinPoolItem(id = "blank", type = PinType.TEXT, text = "   "),
            ),
        )
    }

    @Test
    fun `long text is truncated to the first 200 characters`() {
        val item = PinPoolItem(
            id = "long",
            type = PinType.TEXT,
            text = "a".repeat(200) + "needle",
        )
        val index = PinSearchIndex.from(item)!!

        assertEquals(4, index.score("aaa"))
        assertEquals(0, index.score("needle"))
    }

    @Test
    fun `from builds pinyin and initials for chinese text`() {
        val item = PinPoolItem(id = "cn", type = PinType.TEXT, text = "微信")
        val index = PinSearchIndex.from(item)!!

        assertEquals(2, index.score("weixin"))
        assertEquals(1, index.score("wx"))
    }

    @Test
    fun `pinyin is disabled for text without chinese`() {
        val index = PinSearchIndex("hello world", "helloworld", "hw", pinyinEnabled = false)

        assertEquals(0, index.score("low"))
        assertEquals(3, index.score("world"))
    }

    @Test
    fun `from enables pinyin only for chinese text`() {
        val english = PinSearchIndex.from(
            PinPoolItem(id = "en", type = PinType.TEXT, text = "hello world"),
        )!!
        assertEquals(0, english.score("low"))

        val chinese = PinSearchIndex.from(
            PinPoolItem(id = "cn2", type = PinType.TEXT, text = "微信"),
        )!!
        assertEquals(2, chinese.score("weixin"))
    }
}
