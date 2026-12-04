package dev.mibuds.control.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** 更新判定只看三件事：发布时间、安装时间、是否已忽略。 */
class UpdateCheckTest {

    private fun release(title: String, published: String) = ReleaseInfo(
        title = title,
        publishedAt = Instant.parse(published),
        body = "",
        htmlUrl = "https://example.invalid/release",
        apkUrl = null,
    )

    @Test
    fun `newer release than the installed build notifies`() {
        val r = release("v1.2.0", "2026-12-05T00:00:00Z")
        assertTrue(UpdateChecker.shouldNotify(r, installedAtMillis = 1_000L, currentVersion = "1.1.0", dismissedAtMillis = 0L))
    }

    @Test
    fun `release published before the installed build is ignored`() {
        val r = release("v1.2.0", "2026-12-05T00:00:00Z")
        val installed = Instant.parse("2026-12-06T00:00:00Z").toEpochMilli()
        assertFalse(UpdateChecker.shouldNotify(r, installed, "1.1.0", 0L))
    }

    @Test
    fun `same title as the current version is ignored`() {
        val r = release("1.1.0", "2026-12-05T00:00:00Z")
        assertFalse(UpdateChecker.shouldNotify(r, 1_000L, "1.1.0", 0L))
    }

    @Test
    fun `dismissed release stays quiet`() {
        val r = release("v1.2.0", "2026-12-05T00:00:00Z")
        val dismissed = Instant.parse("2026-12-05T00:00:00Z").toEpochMilli()
        assertFalse(UpdateChecker.shouldNotify(r, 1_000L, "1.1.0", dismissed))
    }

    @Test
    fun `malformed json yields no release`() {
        assertTrue(UpdateChecker.parse("not json") == null)
    }
}