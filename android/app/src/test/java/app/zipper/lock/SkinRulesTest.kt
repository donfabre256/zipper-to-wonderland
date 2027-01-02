package app.zipper.lock

import org.junit.Assert.*
import org.junit.Test

class SkinRulesTest {
    @Test fun gallerySkinsNeedTwoCompletedAds() {
        for (id in listOf("custom-photo", "custom-video")) {
            assertEquals(2, requiredSkinRewards(id))
            assertFalse(rewardCompletesUnlock(id, 1))
            assertTrue(rewardCompletesUnlock(id, 2))
        }
    }
    @Test fun videoSkinsNeedTwoCompletedAds() {
        assertEquals(2, requiredSkinRewards("video-blue-samurai"))
        assertFalse(rewardCompletesUnlock("video-blue-samurai", 1))
        assertTrue(rewardCompletesUnlock("video-blue-samurai", 2))
    }
    @Test fun builtInRewardedSkinsNeedOneAd() {
        assertEquals(1, requiredSkinRewards("inferno"))
        assertFalse(rewardCompletesUnlock("inferno", 0))
        assertTrue(rewardCompletesUnlock("inferno", 1))
    }
    @Test fun premiumRequiresActiveUnexpiredSubscription() {
        assertTrue(validPremiumExpiry(true, 2000, 1000))
        assertFalse(validPremiumExpiry(true, 1000, 1000))
        assertFalse(validPremiumExpiry(false, 2000, 1000))
        PremiumAccess.update(true, 2000)
        assertTrue(PremiumAccess.active(1999))
        assertFalse(PremiumAccess.active(2000))
        PremiumAccess.update(false, 2000)
        assertFalse(PremiumAccess.active(1000))
    }
}
