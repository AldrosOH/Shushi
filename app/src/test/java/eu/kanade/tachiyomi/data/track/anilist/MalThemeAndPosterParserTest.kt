package eu.kanade.tachiyomi.data.track.anilist

import eu.kanade.presentation.home.extractAmbientColorsFromPixels
import eu.kanade.presentation.home.shouldPreloadNextThemeTrack
import eu.kanade.presentation.home.upgradeThemeArtworkUrl
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MalThemeAndPosterParserTest {

    @Test
    fun parsesMultiOpeningAndEndingFromMalDesktopHtml() {
        val html = """
            <div class="theme-songs js-theme-songs opnening">
              <div class="oped-popup" id="js-oped-popup"><table class="oped-popup-table"><tr><td>Popup</td></tr></table></div>
              <table border="0" width="100%">
                <tr>
                  <td width="8%"></td>
                  <td width="84%">
                    <span class="theme-song-index">1:</span>&nbsp;<span class="theme-song-title">"R★O★C★K★S"</span><span class="theme-song-artist"> by Hound Dog</span>&nbsp;<span class="theme-song-episode">(eps 1-25)</span>
                  </td>
                </tr>
                <tr>
                  <td width="8%"></td>
                  <td width="84%">
                    <span class="theme-song-index">2:</span>&nbsp;<a href="#"><span class="theme-song-title">"Haruka Kanata (遥か彼方)"</span></a><span class="theme-song-artist"> by Asian Kung-fu Generation</span>&nbsp;<span class="theme-song-episode">(eps 26-53)</span>
                  </td>
                </tr>
              </table>
            </div>
            <div class="theme-songs js-theme-songs ending">
              <table border="0" width="100%">
                <tr>
                  <td width="8%"></td>
                  <td width="84%">
                    <span class="theme-song-index">1:</span>&nbsp;<a href="#"><span class="theme-song-title">"Wind"</span></a><span class="theme-song-artist"> by Akeboshi</span>&nbsp;<span class="theme-song-episode">(eps 1-25)</span>
                  </td>
                </tr>
              </table>
            </div>
            <div class="detail-characters-list"></div>
        """.trimIndent()

        val songs = parseMalThemeSongsFromHtml(html, "Naruto")
        assertEquals(3, songs.size)
        assertEquals("OP 1", songs[0].label)
        assertEquals("R★O★C★K★S", songs[0].title)
        assertEquals("Hound Dog", songs[0].artist)
        assertEquals("eps 1-25", songs[0].episodeRange)

        assertEquals("OP 2", songs[1].label)
        assertEquals("Haruka Kanata", songs[1].title)
        assertEquals("Asian Kung-fu Generation", songs[1].artist)
        assertEquals("eps 26-53", songs[1].episodeRange)

        assertEquals("ED 1", songs[2].label)
        assertEquals("Wind", songs[2].title)
        assertEquals("Akeboshi", songs[2].artist)
    }

    @Test
    fun parsesPlainTextEndingAndSkipsEmptyOpNotice() {
        val html = """
            <div class="theme-songs js-theme-songs opnening">
              <table><tr><td width="84%">No opening themes have been added to this title.</td></tr></table>
            </div>
            <div class="theme-songs js-theme-songs ending">
              <table border="0" width="100%">
                <tr>
                  <td width="8%"></td>
                  <td width="84%">"Zankoku na Yoru ni Kagayake (残酷な夜に輝け)"<span class="theme-song-artist"> by LiSA</span><input type="hidden" value="" /></td>
                </tr>
              </table>
            </div>
        """.trimIndent()

        val songs = parseMalThemeSongsFromHtml(html, "Demon Slayer")
        assertEquals(1, songs.size)
        assertEquals("ED 1", songs[0].label)
        assertEquals("Zankoku na Yoru ni Kagayake", songs[0].title)
        assertEquals("LiSA", songs[0].artist)
    }

    @Test
    fun upgradesMalOgPosterToLargeAndRejectsFallbackCard() {
        val validHtml =
            """<meta property="og:image" content="https://cdn.myanimelist.net/images/anime/1141/142503.jpg">"""
        val iconHtml =
            """<meta property="og:image" content="https://cdn.myanimelist.net/img/sp/icon/twitter-card.png">"""

        assertEquals(
            "https://cdn.myanimelist.net/images/anime/1141/142503l.jpg",
            parseMalOgPosterUrl(validHtml),
        )
        assertNull(parseMalOgPosterUrl(iconHtml))
    }

    @Test
    fun parsesAnipmRelativeLogoAndBackdropUrls() {
        val json =
            """{"backdrop":"/banners/t/rqbCbjB19amtOtFQbb3K2lgm2zv.webp",""" +
                """"logo":"/logos/t/eHMfVTIwen9anB4HuvQlFRGZFms.webp"}"""
        val art = parseAnipmArtJson(json)
        assertEquals("https://anipm.pk/logos/t/eHMfVTIwen9anB4HuvQlFRGZFms.webp", art?.logoUrl)
        assertEquals("https://anipm.pk/banners/t/rqbCbjB19amtOtFQbb3K2lgm2zv.webp", art?.backdropUrl)
        assertNull(parseAnipmArtJson("""{"backdrop":null,"logo":null}"""))
    }

    @Test
    fun selectsHighResAltPosterOverLowerResMainPosterFromTvMazeImages() {
        val imagesJson = """
            [
              {"id": 10, "type": "poster", "main": true, "resolutions": {"original": {"url": "https://img/main_680.jpg", "width": 680, "height": 1000}}},
              {"id": 11, "type": "poster", "main": false, "resolutions": {"original": {"url": "https://img/alt_2900.jpg", "width": 2900, "height": 4000}}},
              {"id": 12, "type": "background", "main": false, "resolutions": {"original": {"url": "https://img/bg_1920.jpg", "width": 1920, "height": 1080}}}
            ]
        """.trimIndent()
        assertEquals("https://img/alt_2900.jpg", parseTvMazeBestPosterUrl(imagesJson))

        val mainOnlyHdJson = """
            [
              {"id": 1, "type": "poster", "main": false, "resolutions": {"original": {"url": "https://img/alt_640.jpg", "width": 640, "height": 960}}},
              {"id": 2, "type": "poster", "main": true, "resolutions": {"original": {"url": "https://img/main_1447.jpg", "width": 1447, "height": 2048}}}
            ]
        """.trimIndent()
        assertEquals("https://img/main_1447.jpg", parseTvMazeBestPosterUrl(mainOnlyHdJson))
    }

    @Test
    fun parsesAnimeThemesGraphQlSongsAndPrefersNoCreditHdVideo() {
        val gqlJson = """
            {
              "data": {
                "findAnimeByExternalSite": [
                  {
                    "slug": "jujutsu_kaisen",
                    "animethemes": [
                      {
                        "type": "OP",
                        "sequence": 1,
                        "song": {
                          "title": {"romaji": "Kaikai Kitan", "native": "廻廻奇譚"},
                          "performances": [{"artist": {"name": {"main": "Eve"}}}]
                        },
                        "animethemeentries": [
                          {
                            "episodes": "1-13",
                            "version": 1,
                            "videos": {
                              "nodes": [
                                {"link": "https://v.animethemes.moe/JJK-OP1.webm", "resolution": 720, "mimetype": "video/webm", "nc": false, "size": 30000000},
                                {"link": "https://v.animethemes.moe/JJK-OP1-NCBD1080.webm", "resolution": 1080, "mimetype": "video/webm", "nc": true, "size": 55000000}
                              ]
                            }
                          }
                        ]
                      },
                      {
                        "type": "ED",
                        "sequence": null,
                        "song": {
                          "title": {"romaji": "LOST IN PARADISE"},
                          "performances": [{"artist": {"name": {"main": "ALI"}}}, {"artist": {"name": {"main": "AKLO"}}}]
                        },
                        "animethemeentries": [
                          {
                            "episodes": "1-13",
                            "version": 1,
                            "videos": {"nodes": [{"link": "https://v.animethemes.moe/JJK-ED1.webm", "resolution": 1080, "mimetype": "video/webm", "nc": false, "size": 45000000}]}
                          }
                        ]
                      }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val songs = parseAnimeThemesGraphQlJson(gqlJson, "Jujutsu Kaisen")
        assertEquals(2, songs.size)
        assertEquals("OP 1", songs[0].label)
        assertEquals("Kaikai Kitan", songs[0].title)
        assertEquals("Eve", songs[0].artist)
        assertEquals("eps 1-13", songs[0].episodeRange)
        assertEquals("https://v.animethemes.moe/JJK-OP1-NCBD1080.webm", songs[0].videoUrl)

        assertEquals("ED 1", songs[1].label)
        assertEquals("ALI, AKLO", songs[1].artist)
        assertEquals("https://v.animethemes.moe/JJK-ED1.webm", songs[1].videoUrl)
    }

    @Test
    fun parsesTvMazeBestBackdropAndItunesTrackMetadata() {
        val imgsJson = """
            [
              {
                "type": "poster",
                "main": true,
                "resolutions": {"original": {"url": "https://img/p.jpg", "width": 1000, "height": 1500}}
              },
              {
                "type": "background",
                "main": false,
                "resolutions": {"original": {"url": "https://img/bg_hd.jpg", "width": 1920, "height": 1080}}
              },
              {
                "type": "background",
                "main": false,
                "resolutions": {"original": {"url": "https://img/bg_4k.jpg", "width": 3840, "height": 2160}}
              }
            ]
        """.trimIndent()
        assertEquals("https://img/bg_4k.jpg", parseTvMazeBestBackdropUrl(imgsJson))

        val itunesJson = """
            {
              "results": [
                {
                  "trackName": "Kaikai Kitan",
                  "artistName": "Eve",
                  "collectionName": "Kaikai Kitan / Ao no Waltz - EP",
                  "artworkUrl100": "https://is1-ssl.mzstatic.com/image/thumb/100x100bb.jpg",
                  "trackTimeMillis": 221000
                }
              ]
            }
        """.trimIndent()
        val (art, album, dur) = parseItunesTrackMetaJson(itunesJson, "Kaikai Kitan", "Eve")
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/300x300bb.jpg", art)
        assertEquals("Kaikai Kitan / Ao no Waltz - EP", album)
        assertEquals(221000L, dur)
    }

    @Test
    fun upgradesThemeArtworkAndDetectsPreloadThresholdAndAmbientColors() {
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/600x600bb.jpg",
            upgradeThemeArtworkUrl("https://is1-ssl.mzstatic.com/image/thumb/300x300bb.jpg"),
        )
        assertNull(upgradeThemeArtworkUrl("  "))

        assertFalse(shouldPreloadNextThemeTrack(currentSec = 10f, durationSec = 90f))
        assertTrue(shouldPreloadNextThemeTrack(currentSec = 76f, durationSec = 90f))
        assertTrue(shouldPreloadNextThemeTrack(currentSec = 40f, durationSec = 50f))

        val pixels = intArrayOf(
            0xFFE53935.toInt(),
            0xFF1E88E5.toInt(),
            0xFFE53935.toInt(),
        )
        val (primary, secondary) = extractAmbientColorsFromPixels(pixels)
        assertTrue(primary.blue > primary.red)
        assertTrue(secondary.red > secondary.blue)
    }
}
