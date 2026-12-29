package com.bydmate.app.data.docs

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class InAppDocsAssetsTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `all 4 generated doc assets load and are non-empty`() = runTest {
        val repository = InAppDocsRepository(context)

        val changelogRu = repository.loadChangelog(DocLanguage.RU)
        val changelogEn = repository.loadChangelog(DocLanguage.EN)
        val guideRu = repository.loadGuide(DocLanguage.RU)
        val guideEn = repository.loadGuide(DocLanguage.EN)

        assertTrue("changelog_ru must not be empty", changelogRu.releases.isNotEmpty())
        assertTrue("changelog_en must not be empty", changelogEn.releases.isNotEmpty())
        assertTrue("guide_ru sections must not be empty", guideRu.sections.isNotEmpty())
        assertTrue("guide_ru quickChips must not be empty", guideRu.quickChips.isNotEmpty())
        assertTrue("guide_en sections must not be empty", guideEn.sections.isNotEmpty())
        assertTrue("guide_en quickChips must not be empty", guideEn.quickChips.isNotEmpty())
    }

    @Test
    fun `both changelogs start at MyBYD 1_0_0 and do not carry the original app history`() = runTest {
        val repository = InAppDocsRepository(context)
        for (language in listOf(DocLanguage.EN, DocLanguage.RU)) {
            val versions = repository.loadChangelog(language).releases.map { it.version }
            assertTrue("$language misses 1.0.0: $versions", "1.0.0" in versions)
            assertFalse("$language still lists the original versions: $versions", "5.3.0" in versions)
        }
    }

    @Test
    fun `generated JSON assets contain zero private terms or shields_io badges`() {
        val assetPaths = listOf(
            "docs/changelog_ru.json",
            "docs/changelog_en.json",
            "docs/guide_ru.json",
            "docs/guide_en.json",
        )
        val forbiddenMarkers = listOf(
            "bydmate-alice",
            "duckdns",
            "bydmate-bridge",
            "bridge.ai-handler",
            "умный дом",
            "smart home",
            "канал алисы",
            "alice channel",
            "img.shields.io",
        )

        for (assetPath in assetPaths) {
            val rawLower = context.assets.open(assetPath).bufferedReader().use { it.readText() }.lowercase()
            for (marker in forbiddenMarkers) {
                assertFalse(
                    "Generated asset $assetPath must not contain '$marker'",
                    rawLower.contains(marker),
                )
            }
        }
    }

    @Test
    fun `guide assets exclude Screenshots section and resolve every quickChip anchor`() = runTest {
        val repository = InAppDocsRepository(context)

        for (lang in listOf(DocLanguage.RU, DocLanguage.EN)) {
            val guide = repository.loadGuide(lang)

            assertFalse(
                "guide_${lang.code} must not include Screenshots/Скриншоты section",
                guide.sections.any { section ->
                    section.title.contains("Скриншоты", ignoreCase = true) ||
                        section.title.contains("Screenshots", ignoreCase = true) ||
                        section.id.equals("скриншоты", ignoreCase = true) ||
                        section.id.equals("screenshots", ignoreCase = true)
                },
            )

            for (chip in guide.quickChips) {
                val resolved = InAppDocsParser.findSectionByAnchor(guide, chip.anchor)
                assertNotNull(
                    "QuickChip '${chip.label}' anchor '#${chip.anchor}' must resolve in guide_${lang.code}",
                    resolved,
                )
            }
        }
    }

    @Test
    fun `searchHelp returns relevant top hits for EN HUD and RU автоматизация`() = runTest {
        val repository = InAppDocsRepository(context)

        val enHits = repository.searchHelp("HUD", DocLanguage.EN, limit = 5)
        assertTrue("Expected non-empty search hits for 'HUD'", enHits.isNotEmpty())
        assertTrue(
            "Expected top hit to reference HUD, was '${enHits.first().sectionTitle}'",
            enHits.first().sectionTitle.contains("HUD", ignoreCase = true) ||
                enHits.first().snippet.contains("HUD", ignoreCase = true),
        )

        val ruHits = repository.searchHelp("автоматизация", DocLanguage.RU, limit = 5)
        assertTrue("Expected non-empty search hits for 'автоматизация'", ruHits.isNotEmpty())
        assertTrue(
            "Expected top hit to reference автоматизация, was '${ruHits.first().sectionTitle}'",
            ruHits.first().sectionTitle.contains("автоматизац", ignoreCase = true) ||
                ruHits.first().snippet.contains("автоматизац", ignoreCase = true),
        )
    }

    @Test
    fun `the guide the app shows has no donation or Telegram bot instructions`() = runTest {
        val repository = InAppDocsRepository(context)
        assertTrue(repository.loadGuide(DocLanguage.EN).sections.isNotEmpty())

        val raw = context.assets.open("docs/guide_en.json").bufferedReader().use { it.readText() }
        for (gone in listOf("lava.top", "yoomoney", "BotFather", "Telegram bot", "Telegram report", "Sponsor the Project")) {
            assertFalse("guide_en.json still mentions $gone", raw.contains(gone, ignoreCase = true))
        }
    }
}
