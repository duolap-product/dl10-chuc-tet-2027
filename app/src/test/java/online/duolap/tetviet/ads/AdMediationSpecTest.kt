package online.duolap.tetviet.ads

import com.google.android.gms.ads.AdValue
import org.junit.Assert.assertEquals
import org.junit.Test

class AdMediationSpecTest {

    private fun testCatalog(
        rewardedAction: String = "r-action",
        rewardedBoard: String = "r-board",
        rewardedLucky: String = "r-lucky",
        rewardedFeature: String = "r-feature",
        interstitialAction: String = "i-action",
        interstitialBoard: String = "i-board",
        interstitialLucky: String = "i-lucky",
        interstitialFeature: String = "i-feature"
    ) = AdUnitCatalog(
        appOpenId = "app-open",
        bannerDefaultId = "b-default",
        bannerTetCustomsId = "b-customs",
        bannerTetPhotosId = "b-photos",
        bannerMusicSelectionId = "b-music",
        rewardedDefaultId = "r-default",
        rewardedActionGamesId = rewardedAction,
        rewardedBoardGamesId = rewardedBoard,
        rewardedLuckyId = rewardedLucky,
        rewardedFeatureId = rewardedFeature,
        interstitialDefaultId = "i-default",
        interstitialActionGamesId = interstitialAction,
        interstitialBoardGamesId = interstitialBoard,
        interstitialLuckyId = interstitialLucky,
        interstitialFeatureId = interstitialFeature
    )

    @Test
    fun allPlacementsRouteToExpectedGroupUnit() {
        val catalog = testCatalog()

        assertEquals("b-customs", catalog.bannerUnitId(AdPlacement.BANNER_TET_CUSTOMS))
        assertEquals("b-photos", catalog.bannerUnitId(AdPlacement.BANNER_TET_PHOTOS))
        assertEquals("b-music", catalog.bannerUnitId(AdPlacement.BANNER_MUSIC_SELECTION))

        assertEquals("r-action", catalog.rewardedUnitId(AdPlacement.DAP_CHUOT_REVIVE))
        assertEquals("r-action", catalog.rewardedUnitId(AdPlacement.DAP_CHUOT_DOUBLE_COINS))
        assertEquals("r-action", catalog.rewardedUnitId(AdPlacement.DE_PHI_REVIVE))
        assertEquals("r-action", catalog.rewardedUnitId(AdPlacement.DE_PHI_DOUBLE_COINS))

        assertEquals("r-board", catalog.rewardedUnitId(AdPlacement.OAN_QUAN_HINT))
        assertEquals("r-board", catalog.rewardedUnitId(AdPlacement.OAN_QUAN_UNDO))
        assertEquals("r-board", catalog.rewardedUnitId(AdPlacement.OAN_QUAN_DOUBLE_COINS))
        assertEquals("r-board", catalog.rewardedUnitId(AdPlacement.XO_DOUBLE_COINS))

        assertEquals("r-lucky", catalog.rewardedUnitId(AdPlacement.BAUCUA_DOUBLE_GIFT))
        assertEquals("r-lucky", catalog.rewardedUnitId(AdPlacement.BAUCUA_EXTRA_COINS))
        assertEquals("r-lucky", catalog.rewardedUnitId(AdPlacement.DAILY_CHECKIN_DOUBLE))

        assertEquals("r-feature", catalog.rewardedUnitId(AdPlacement.UNLOCK_FEATURE))
        assertEquals("r-feature", catalog.rewardedUnitId(AdPlacement.WISHING_EXTRA_WISH))

        assertEquals("i-action", catalog.interstitialUnitId(AdPlacement.DAP_CHUOT_BREAK))
        assertEquals("i-action", catalog.interstitialUnitId(AdPlacement.DE_PHI_BREAK))
        assertEquals("i-board", catalog.interstitialUnitId(AdPlacement.OAN_QUAN_BREAK))
        assertEquals("i-board", catalog.interstitialUnitId(AdPlacement.XO_BREAK))
        assertEquals("i-lucky", catalog.interstitialUnitId(AdPlacement.LUCKY_WHEEL_SPIN))
        assertEquals("i-feature", catalog.interstitialUnitId(AdPlacement.CARD_SAVED))
        assertEquals("i-feature", catalog.interstitialUnitId(AdPlacement.WISHING_LANTERN_BREAK))
    }

    @Test
    fun emptyGroupIdsFallbackToDefaultUnits() {
        val catalog = testCatalog(
            rewardedAction = "",
            rewardedBoard = "",
            rewardedLucky = "",
            rewardedFeature = "",
            interstitialAction = "",
            interstitialBoard = "",
            interstitialLucky = "",
            interstitialFeature = ""
        )

        AdPlacement.entries.forEach { placement ->
            when (placement.format) {
                AdPlacement.AdFormat.REWARDED -> assertEquals("r-default", catalog.rewardedUnitId(placement))
                AdPlacement.AdFormat.INTERSTITIAL -> assertEquals("i-default", catalog.interstitialUnitId(placement))
                AdPlacement.AdFormat.BANNER, AdPlacement.AdFormat.APP_OPEN -> Unit
            }
        }
        assertEquals("r-default", catalog.rewardedUnitId(null))
        assertEquals("i-default", catalog.interstitialUnitId(null))
    }

    @Test
    fun mediationFormattingHelpersMapExpectedValues() {
        assertEquals("precise", AdMediationSpec.precisionLabel(AdValue.PrecisionType.PRECISE))
        assertEquals("estimated", AdMediationSpec.precisionLabel(AdValue.PrecisionType.ESTIMATED))
        assertEquals("publisher_provided", AdMediationSpec.precisionLabel(AdValue.PrecisionType.PUBLISHER_PROVIDED))
        assertEquals("unknown", AdMediationSpec.precisionLabel(AdValue.PrecisionType.UNKNOWN))

        assertEquals(0.0125, AdMediationSpec.microsToCurrencyValue(12_500L), 1e-9)
        assertEquals("meta", AdMediationSpec.shortAdapterKey("com.google.ads.mediation.facebook.FacebookMediationAdapter"))
        assertEquals("pangle", AdMediationSpec.shortAdapterKey("com.google.ads.mediation.pangle.PangleMediationAdapter"))
        assertEquals("admob", AdMediationSpec.shortAdapterKey("com.google.ads.mediation.admob.AdMobAdapter"))
        assertEquals("unknown", AdMediationSpec.shortAdapterKey(null))
    }
}
