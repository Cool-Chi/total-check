package com.example.totalcheck.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 純 JVM 單元測試: 驗證 [LiveIconSpec] 免遷移編解碼協定, 1..2 字素簇截斷,
 * 複合 Emoji 字素簇 (國旗 / ZWJ / 變體選擇器 / 膚色修飾符 / 鍵帽) 安全截斷,
 * 以及舊版裸 Emoji 強制回退 [LiveIconSpec.DefaultBell] (全採規格字面值斷言).
 */
class LiveIconSpecTest {

    @Test
    fun decode_nullBlankAndLegacyBareEmoji_fallsBackToDefaultBell() {
        assertEquals(LiveIconSpec.DefaultBell, LiveIconSpec.decode(null))
        assertEquals(LiveIconSpec.DefaultBell, LiveIconSpec.decode(""))
        assertEquals(LiveIconSpec.DefaultBell, LiveIconSpec.decode("   "))
        assertEquals(LiveIconSpec.DefaultBell, LiveIconSpec.decode("💊"))
        assertEquals(LiveIconSpec.DefaultBell, LiveIconSpec.decode("🎒"))
        assertEquals(LiveIconSpec.DefaultBell, LiveIconSpec.decode("🔑"))
        assertEquals(LiveIconSpec.DefaultBell, LiveIconSpec.decode("👨‍👩‍👧‍👦"))
        assertEquals(LiveIconSpec.DefaultBell, LiveIconSpec.decode("plain_text"))
        assertNull(LiveIconSpec.DefaultBell.encode())
    }

    @Test
    fun decodeAndEncode_libraryIcon_validatesAgainstCatalogKeys() {
        val starSpec = LiveIconSpec.decode("icon:star")
        assertEquals(LiveIconSpec.LibraryIcon("star"), starSpec)
        assertEquals("icon:star", starSpec.encode())

        val medicalSpec = LiveIconSpec.decode("  icon:medical  ")
        assertEquals(LiveIconSpec.LibraryIcon("medical"), medicalSpec)
        assertEquals("icon:medical", medicalSpec.encode())

        // Invalid or non-canonical icon keys fall back to DefaultBell
        assertEquals(LiveIconSpec.DefaultBell, LiveIconSpec.decode("icon:"))
        assertEquals(LiveIconSpec.DefaultBell, LiveIconSpec.decode("icon:   "))
        assertEquals(LiveIconSpec.DefaultBell, LiveIconSpec.decode("icon:unknown"))
        assertEquals(LiveIconSpec.DefaultBell, LiveIconSpec.decode("icon:bolt"))
        assertNull(LiveIconSpec.LibraryIcon("nonexistent").encode())
    }

    @Test
    fun decodeAndSanitize_customText_handlesOneTwoAndTruncatedCharsAndControls() {
        assertEquals(LiveIconSpec.CustomText("藥"), LiveIconSpec.decode("text:藥"))
        assertEquals("text:藥", LiveIconSpec.CustomText("藥").encode())

        assertEquals(LiveIconSpec.CustomText("帶傘"), LiveIconSpec.decode("text:帶傘"))
        assertEquals("text:帶傘", LiveIconSpec.CustomText("帶傘").encode())

        // Truncates beyond 2 grapheme clusters
        assertEquals(LiveIconSpec.CustomText("記得"), LiveIconSpec.decode("text:記得帶傘"))
        assertEquals(LiveIconSpec.CustomText("A1"), LiveIconSpec.decode("text:A1B2"))
        assertEquals("記得", LiveIconSpec.sanitizeCustomText("  記得帶傘  "))
        assertEquals("藥", LiveIconSpec.sanitizeCustomText("\n\t\u0007 藥 \r"))

        // Empty or control-only content falls back to DefaultBell / null
        assertEquals(LiveIconSpec.DefaultBell, LiveIconSpec.decode("text:"))
        assertEquals(LiveIconSpec.DefaultBell, LiveIconSpec.decode("text:   "))
        assertEquals(LiveIconSpec.DefaultBell, LiveIconSpec.decode("text:\u0000\u0007\n\t"))
        assertNull(LiveIconSpec.sanitizeCustomText(""))
        assertNull(LiveIconSpec.sanitizeCustomText("   "))
        assertNull(LiveIconSpec.sanitizeCustomText("\u0007\r\n"))
        assertNull(LiveIconSpec.CustomText("   ").encode())
    }

    @Test
    fun sanitizeCustomText_preservesCompositeEmojiGraphemeClustersWhenTruncatingToTwo() {
        // Regional indicator flags (2 flags kept, 3rd truncated without splitting flag pairs)
        assertEquals("🇹🇼🇯🇵", LiveIconSpec.sanitizeCustomText("🇹🇼🇯🇵🇺🇸"))
        assertEquals(LiveIconSpec.CustomText("🇹🇼🇯🇵"), LiveIconSpec.decode("text:🇹🇼🇯🇵🇺🇸"))

        // ZWJ family emoji counts as 1 cluster, followed by pill emoji as 2nd cluster
        assertEquals("👨‍👩‍👧‍👦💊", LiveIconSpec.sanitizeCustomText("👨‍👩‍👧‍👦💊🔑"))
        assertEquals(LiveIconSpec.CustomText("👨‍👩‍👧‍👦💊"), LiveIconSpec.decode("text:👨‍👩‍👧‍👦💊🔑"))

        // Variation selector-16 emojis
        assertEquals("☀️☂️", LiveIconSpec.sanitizeCustomText("☀️☂️⚡"))

        // Skin tone modifiers
        assertEquals("👍🏽👋🏻", LiveIconSpec.sanitizeCustomText("👍🏽👋🏻🙏"))

        // Keycap sequences
        assertEquals("1️⃣2️⃣", LiveIconSpec.sanitizeCustomText("1️⃣2️⃣3️⃣"))

        // Mixed emoji + Chinese text
        assertEquals("💊早", LiveIconSpec.sanitizeCustomText("💊早晚"))
    }
}
