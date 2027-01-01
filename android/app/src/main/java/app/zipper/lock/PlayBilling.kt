package app.zipper.lock

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.android.billingclient.api.acknowledgePurchase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

const val MONTHLY_PRODUCT_ID = "premium_monthly"

/** Google Play purchases become entitlements only after the server verifies them. */
class PlayBilling(
    context: Context,
    private val auth: CloudAuth,
) : PurchasesUpdatedListener {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("play_subscription", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var product: ProductDetails? = null
    private var connecting = false
    private var processingPurchases = false

    val verificationReady = mutableStateOf(false)
    val active = mutableStateOf(false)
    val expiresAt = mutableLongStateOf(0L)
    val price = mutableStateOf("$1.00 / month")
    val busy = mutableStateOf(false)
    val notice = mutableStateOf<String?>(null)

    private val client = BillingClient.newBuilder(app)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    fun start() {
        restoreCachedAccess()
        connect()
    }

    private fun connect() {
        if (connecting || client.isReady) return
        connecting = true
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                connecting = false
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    scope.launch { loadProduct() }
                    if (auth.session.value != null) restorePurchases()
                }
            }
            override fun onBillingServiceDisconnected() { connecting = false }
        })
    }

    private suspend fun loadProduct() {
        val params = QueryProductDetailsParams.newBuilder().setProductList(listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(MONTHLY_PRODUCT_ID)
                .setProductType(BillingClient.ProductType.SUBS)
                .build(),
        )).build()
        val result = client.queryProductDetails(params)
        product = result.productDetailsList?.firstOrNull()
        val offer = product?.subscriptionOfferDetails?.firstOrNull { it.offerId == null && it.pricingPhases.pricingPhaseList.any { phase -> phase.billingPeriod == "P1M" } }
        val formatted = offer?.pricingPhases?.pricingPhaseList?.firstOrNull()?.formattedPrice
        if (formatted != null) price.value = "$formatted / month"
    }

    private fun restoreCachedAccess() {
        val userId = auth.session.value?.userId
        val cachedExpiry = prefs.getLong("expiry", 0L)
        expiresAt.value = if (userId != null && prefs.getString("user", null) == userId &&
            System.currentTimeMillis() - prefs.getLong("verified_at", 0L) < 3_600_000)
            minOf(cachedExpiry, prefs.getLong("verified_at", 0L) + 3_600_000) else 0L
        active.value = expiresAt.value > System.currentTimeMillis()
        PremiumAccess.update(active.value, expiresAt.value)
    }

    fun onSessionChanged() {
        restoreCachedAccess()
        notice.value = null
        verificationReady.value = false
        scope.launch {
            refreshFromBackend()
            if (auth.session.value != null) {
                connect()
                if (client.isReady) restorePurchases()
            }
        }
    }

    suspend fun refreshFromBackend() {
        if (auth.session.value == null) {
            active.value = false
            expiresAt.value = 0L
            PremiumAccess.update(false, 0L)
            return
        }
        try {
            val json = auth.backendRequest("/api/public/android/subscription")
            applyStatus(json)
        } catch (_: Exception) {
            restoreCachedAccess()
        }
    }

    private fun applyStatus(json: JSONObject) {
        val userId = auth.session.value?.userId ?: return
        verificationReady.value = json.optBoolean("verificationConfigured")
        val expiryText = json.optString("expiresAt")
        val expiry = if (expiryText.isBlank() || expiryText == "null") 0L
            else runCatching { java.time.Instant.parse(expiryText).toEpochMilli() }.getOrDefault(0L)
        val granted = json.optBoolean("active") && expiry > System.currentTimeMillis()
        active.value = granted
        PremiumAccess.update(granted, minOf(expiry, System.currentTimeMillis() + 3_600_000))
        expiresAt.value = if (granted) expiry else 0L
        prefs.edit().putString("user", userId).putLong("expiry", expiresAt.value).putLong("verified_at", System.currentTimeMillis()).apply()
    }

    fun subscribe(activity: Activity) {
        if (auth.session.value == null) {
            notice.value = "Sign in before subscribing."
            return
        }
        if (!verificationReady.value) {
            notice.value = "Payments are not ready yet. No charge will be made until Play verification is configured."
            return
        }
        val details = product
        val offer = details?.subscriptionOfferDetails?.firstOrNull { it.offerId == null && it.pricingPhases.pricingPhaseList.any { phase -> phase.billingPeriod == "P1M" } }
        if (details == null || offer == null) {
            notice.value = "The $1 monthly plan is not available yet. Check Play Console setup or try again."
            scope.launch { connect(); if (client.isReady) loadProduct() }
            return
        }
        val accountId = auth.session.value?.userId?.replace("-", "") ?: return
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(
            BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(details).setOfferToken(offer.offerToken).build(),
        )).setObfuscatedAccountId(accountId).build()
        val result = client.launchBillingFlow(activity, params)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            notice.value = "Google Play could not open checkout (code ${result.responseCode})."
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> processPurchases(purchases.orEmpty())
            BillingClient.BillingResponseCode.USER_CANCELED -> notice.value = "Purchase cancelled."
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> restorePurchases()
            else -> notice.value = "Google Play purchase did not complete (code ${result.responseCode})."
        }
    }

    fun restorePurchases() {
        if (!client.isReady || auth.session.value == null) return
        scope.launch {
            val result = client.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build(),
            )
            processPurchases(result.purchasesList)
        }
    }

    private fun processPurchases(purchases: List<Purchase>) {
        if (processingPurchases || auth.session.value == null) return
        processingPurchases = true
        busy.value = true
        scope.launch {
            try {
                val eligible = purchases.filter {
                    it.purchaseState == Purchase.PurchaseState.PURCHASED && it.products.contains(MONTHLY_PRODUCT_ID)
                }
                if (eligible.isEmpty()) {
                    refreshFromBackend()
                    if (!active.value) notice.value = "No active monthly subscription was found for this Play account."
                }
                for (purchase in eligible) {
                    val response = auth.backendRequest("/api/public/android/subscription", JSONObject()
                        .put("purchaseToken", purchase.purchaseToken))
                    applyStatus(response)
                    if (active.value && !purchase.isAcknowledged) {
                        val result = client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder()
                            .setPurchaseToken(purchase.purchaseToken).build())
                        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                            notice.value = "Subscription is active, but Google Play acknowledgement will be retried."
                        }
                    }
                }
                if (active.value) notice.value = "Premium active — every skin is unlocked and ads are removed."
            } catch (error: Exception) {
                notice.value = error.message ?: "Could not verify the purchase. No access was granted."
            } finally {
                processingPurchases = false
                busy.value = false
            }
        }
    }

    fun manageSubscription(activity: Activity) {
        val uri = Uri.parse("https://play.google.com/store/account/subscriptions?package=${activity.packageName}&sku=$MONTHLY_PRODUCT_ID")
        activity.startActivity(Intent(Intent.ACTION_VIEW, uri))
    }

    fun close() { client.endConnection(); scope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
}
