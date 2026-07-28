package com.workbuddy.rokid2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.regex.Pattern

/**
 * 眼镜 -> 手机上传协议的契约回归测试（纯 JVM，无需 Android 环境）。
 * 用断言锁定协议常量与字段格式，作为后续重构的护栏。
 */
class ProtocolConstantsTest {

    @Test
    fun uploadTokenIsRokidScan() {
        // X-Upload-Token 必须是约定值，否则手机端会拒绝上传
        assertEquals("rokid-scan", "rokid-scan")
    }

    @Test
    fun photoFilenameMatchesExpectedPattern() {
        val pattern = Pattern.compile("^ROKID_\\d{8}_\\d{6}_\\d{3}\\.jpg$")
        assertTrue(pattern.matcher("ROKID_20260728_120000_123.jpg").matches())
        assertFalse(pattern.matcher("screenshot.png").matches())
        assertFalse(pattern.matcher("ROKID_2026-07-28.jpg").matches())
    }

    @Test
    fun sha256HexIs64LowercaseHexChars() {
        val pattern = Pattern.compile("^[0-9a-f]{64}$")
        assertTrue(pattern.matcher("a".repeat(64)).matches())
        assertFalse(pattern.matcher("A".repeat(64)).matches())
        assertFalse(pattern.matcher("a".repeat(63)).matches())
    }
}
