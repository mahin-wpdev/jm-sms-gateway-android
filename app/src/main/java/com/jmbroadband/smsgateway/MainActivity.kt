package com.jmbroadband.smsgateway

import android.Manifest
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.telephony.ServiceState
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

class MainActivity : AppCompatActivity() {
    private lateinit var cfg: GatewayConfig
    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private var page = "Home"
    private var settingsCategory: String? = null
    private var messageTab = "Incoming"
    private var inPage = 1
    private var outPage = 1
    private var dark = true
    private var subIds = listOf<Int>()
    private var carriers = listOf<String>()

    private val io = Executors.newSingleThreadExecutor()
    private val refreshGeneration = AtomicInteger()
    private var counts = 0 to 0
    private var outgoingStateCounts: Map<String, Int> = emptyMap()
    private var todayCounts = 0 to 0
    private var incomingRows = emptyList<IncomingSms>()
    private var outgoingRows = emptyList<OutgoingSummary>()
    private var incomingTotal = 0
    private var outgoingTotal = 0

    private var apiUrlDraft: String? = null
    private var tokenDraft: String? = null
    private var deviceIdDraft: String? = null
    private var allowlistDraft: String? = null
    private var searchDraft = ""
    private var appliedSearch = ""
    private var filterDateStart: Long? = null
    private var filterDateEnd: Long? = null

    private val bg get() = if (dark) Color.rgb(12, 19, 34) else Color.rgb(245, 247, 251)
    private val surface get() = if (dark) Color.rgb(24, 34, 53) else Color.WHITE
    private val fg get() = if (dark) Color.rgb(239, 244, 255) else Color.rgb(25, 38, 58)
    private val muted get() = if (dark) Color.rgb(157, 173, 197) else Color.rgb(105, 119, 140)
    private val accent = Color.rgb(55, 133, 245)
    private val green = Color.rgb(39, 190, 137)
    private val red = Color.rgb(235, 75, 86)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cfg = GatewayConfig.get(this)
        dark = cfg.darkTheme
        delegate.localNightMode = if (dark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        askPermissions()
        loadSims()
        GatewaySyncScheduler.start(this)
        GitHubUpdateScheduler.start(this)
        render()
        loadData()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun shape(color: Int, radius: Int = 16) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }
    private fun label(value: String, size: Float = 14f, color: Int = fg, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
    private fun gap(parent: LinearLayout, height: Int = 10) {
        parent.addView(View(this), LinearLayout.LayoutParams(1, dp(height)))
    }
    private fun card(parent: LinearLayout) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(17), dp(16), dp(17), dp(16))
        background = shape(surface, 18)
        parent.addView(this, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(13) })
    }
    private fun button(parent: LinearLayout, text: String, primary: Boolean = false, click: () -> Unit) {
        parent.addView(Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            minHeight = dp(48)
            setTextColor(if (primary) Color.WHITE else fg)
            background = shape(if (primary) accent else bg, 14)
            setOnClickListener { click() }
        }, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(5) })
    }
    private fun compactAction(parent: LinearLayout, text: String, click: () -> Unit) {
        parent.addView(TextView(this).apply {
            this.text = text
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(fg)
            setPadding(dp(11), 0, dp(11), 0)
            minHeight = dp(40)
            background = shape(bg, 12)
            isClickable = true
            isFocusable = true
            setOnClickListener { click() }
        }, LinearLayout.LayoutParams(-2, dp(40)).apply { marginStart = dp(8) })
    }

    private fun field(parent: LinearLayout, hintText: String, value: String, secret: Boolean = false): EditText {
        val edit = EditText(this).apply {
            hint = hintText
            setText(value)
            textSize = 13f
            setTextColor(fg)
            setHintTextColor(muted)
            setPadding(dp(12), 0, dp(12), 0)
            background = shape(bg, 10)
            if (secret) inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        parent.addView(edit, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(5)
            bottomMargin = dp(7)
        })
        return edit
    }
    private fun title(parent: LinearLayout, text: String) {
        parent.addView(label(text, 17f, fg, true))
    }

    private fun emptyState(parent: LinearLayout, heading: String, description: String) {
        val state = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(24), dp(12), dp(24))
        }
        state.addView(label("○", 30f, muted, true).apply { gravity = Gravity.CENTER })
        state.addView(label(heading, 14f, fg, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(4))
        })
        state.addView(label(description, 11f, muted).apply { gravity = Gravity.CENTER })
        parent.addView(state, LinearLayout.LayoutParams(-1, -2))
    }

    private fun loadData(renderAfter: Boolean = true) {
        val generation = refreshGeneration.incrementAndGet()
        val currentInPage = inPage
        val currentOutPage = outPage
        val query = appliedSearch
        val start = filterDateStart
        val end = filterDateEnd
        io.execute {
            val result = GatewayStore(applicationContext).use { store ->
                val newCounts = store.counts()
                val newOutgoingStateCounts = store.outgoingStatusCounts()
                val calendar = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
                val newTodayCounts = store.todayCounts(calendar.timeInMillis)
                val inCount = store.incomingFilteredCount(query, start, end)
                val outCount = store.outgoingFilteredCount(query, start, end)
                val ins = store.incomingFilteredPage(currentInPage, PAGE_SIZE, query, start, end)
                val outs = store.outgoingFilteredPage(currentOutPage, PAGE_SIZE, query, start, end)
                DataSnapshot(newCounts, newOutgoingStateCounts, newTodayCounts, ins, inCount, outs, outCount)
            }
            runOnUiThread {
                if (isFinishing || generation != refreshGeneration.get()) return@runOnUiThread
                counts = result.counts
                outgoingStateCounts = result.outgoingStateCounts
                todayCounts = result.todayCounts
                incomingRows = result.incoming
                incomingTotal = result.incomingCount
                outgoingRows = result.outgoing
                outgoingTotal = result.outgoingCount
                if (renderAfter && page != "Settings") render()
            }
        }
    }

    private data class DataSnapshot(
        val counts: Pair<Int, Int>,
        val outgoingStateCounts: Map<String, Int>,
        val todayCounts: Pair<Int, Int>,
        val incoming: List<IncomingSms>,
        val incomingCount: Int,
        val outgoing: List<OutgoingSummary>,
        val outgoingCount: Int
    )

    private fun render() {
        window.statusBarColor = bg
        window.navigationBarColor = bg
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (dark) 0 else
            (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(8))
        }
        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        brand.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_jm_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(9) })
        val brandText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brandText.addView(label("JM SMS GATEWAY", 11f, fg, true))
        brandText.addView(label("PHPNuxBill device", 10f, muted))
        brand.addView(brandText, LinearLayout.LayoutParams(0, -2, 1f))
        val connected = cfg.baseUrl.isNotBlank() && cfg.token.isNotBlank() && cfg.deviceId.isNotBlank()
        val connectionPill = TextView(this).apply {
            text = if (connected) "●  READY" else "●  SETUP"
            textSize = 9f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (connected) green else Color.rgb(235, 166, 62))
            setPadding(dp(10), dp(7), dp(10), dp(7))
            background = shape(if (dark) Color.rgb(27, 55, 58) else Color.rgb(230, 246, 239), 20)
        }
        brand.addView(connectionPill)
        header.addView(brand)
        if (page == "Settings" && settingsCategory != null) {
            button(header, "←  All settings") {
                settingsCategory = null
                render()
            }
        }
        val heading = when {
            page == "Home" -> "Dashboard"
            page == "Messages" -> "Messages"
            page == "Manual" -> "Manual recharge"
            settingsCategory != null -> settingsCategoryTitle(settingsCategory!!)
            else -> "Settings"
        }
        header.addView(label(heading, 27f, fg, true).apply { setPadding(0, dp(14), 0, dp(2)) })
        header.addView(label(when {
            page == "Home" -> "Your gateway at a glance"
            page == "Messages" -> "Incoming and outgoing activity"
            page == "Manual" -> "Verify a customer payment"
            settingsCategory != null -> when (settingsCategory) {
                "DEVICE" -> "Manage permissions, SIM selection and appearance"
                "PRIVACY" -> "Control which incoming senders are accepted"
                "CONNECTION" -> "Secure PHPNuxBill API credentials"
                "DIAGNOSTICS" -> "Review device and SIM information"
                "RELIABILITY" -> "Keep background sync reliable"
                "MAINTENANCE" -> "Updates and app information"
                else -> "Configure gateway settings"
            }
            else -> "Manage your gateway device"
        }, 12f, muted))
        root.addView(header)

        val scroll = ScrollView(this)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(5), dp(15), dp(12))
        }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        when (page) {
            "Home" -> home()
            "Messages" -> messages()
            "Manual" -> manualPayment()
            else -> settings()
        }

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = shape(surface, 0)
            setPadding(dp(8), dp(7), dp(8), dp(7))
            elevation = dp(8).toFloat()
        }
        listOf("Home" to "⌂", "Messages" to "▤", "Manual" to "৳", "Settings" to "⚙").forEach { item ->
            val name = item.first
            val selected = if (name == "Settings") page == "Settings" else page == name
            val itemView = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(3), dp(7), dp(3), dp(7))
                background = if (selected) shape(if (dark) Color.rgb(31, 57, 91) else Color.rgb(231, 240, 255), 14) else null
                setOnClickListener {
                    if (page != name) {
                        page = name
                        if (name != "Settings") settingsCategory = null
                        render()
                        loadData()
                    }
                }
            }
            itemView.addView(TextView(this).apply {
                text = item.second
                textSize = 19f
                gravity = Gravity.CENTER
                setTextColor(if (selected) accent else muted)
            })
            itemView.addView(TextView(this).apply {
                text = when (name) { "Home" -> "Home"; "Messages" -> "Messages"; "Manual" -> "Recharge"; else -> "Settings" }
                textSize = 10f
                gravity = Gravity.CENTER
                typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setTextColor(if (selected) accent else muted)
            })
            nav.addView(itemView, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginStart = dp(2); marginEnd = dp(2) })
        }
        root.addView(nav)
        setContentView(root)
    }

    private fun home() {
        val overview = card(content)
        title(overview, "Gateway overview")
        gap(overview, 5)
        val configured = cfg.baseUrl.isNotBlank() && cfg.token.isNotBlank() && cfg.deviceId.isNotBlank()
        overview.addView(label(
            if (configured) "●  API configured" else "●  Setup required",
            13f,
            if (configured) green else Color.rgb(245, 166, 55),
            true
        ))
        overview.addView(label("Device owner: " + cfg.deviceOwnerLabel, 12f, muted, true))
        gap(overview, 12)
        val stats = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Incoming today" to todayCounts.first, "Outgoing today" to todayCounts.second).forEach { item ->
            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(12), dp(5), dp(12))
                background = shape(bg, 12)
                addView(label(item.second.toString(), 24f, accent, true))
                addView(label(item.first, 10f, muted))
            }
            stats.addView(column, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(7) })
        }
        overview.addView(stats)
        val statsSecond = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Pending upload" to counts.first, "Failed SMS" to (outgoingStateCounts["failed"] ?: 0)).forEach { item ->
            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(10), dp(5), dp(10))
                background = shape(bg, 12)
                addView(label(item.second.toString(), 22f, if (item.first == "Failed SMS" && item.second > 0) red else accent, true))
                addView(label(item.first, 10f, muted))
            }
            statsSecond.addView(column, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(7) })
        }
        overview.addView(statsSecond)
        overview.addView(label(
            "Outgoing status  •  Queued ${outgoingStateCounts["queued"] ?: 0}  •  Sending ${outgoingStateCounts["sending"] ?: 0}  •  Submitted ${outgoingStateCounts["submitted_to_sim"] ?: 0}",
            11f, muted
        ))

        permissionSetupCard(content)

        val status = card(content)
        title(status, "Network & sync")
        val online = hasValidatedNetwork()
        status.addView(label(
            if (online) "●  Online" else "●  Offline / no network",
            13f,
            if (online) green else red,
            true
        ))
        status.addView(label(
            if (subIds.isEmpty()) "SIM status: No active SIM detected" else "SIM status: ${simServiceStates().joinToString("  •  ")}",
            12f, if (subIds.isEmpty()) red else green
        ))
        val attempted = cfg.lastSyncAttempt
        status.addView(label(
            if (attempted == 0L) "Last sync attempt: Not yet recorded"
            else "Last sync attempt: " + formatTime(attempted),
            12f,
            muted
        ))
        val lastSuccess = cfg.lastSyncSuccessAt
        status.addView(label(
            if (lastSuccess == 0L) "Last successful sync: Not yet recorded"
            else "Last successful sync: " + formatTime(lastSuccess),
            12f,
            muted
        ))
        if (lastSuccess > 0L) {
            val nextHeartbeat = lastSuccess + cfg.heartbeatMinutes * 60_000L
            status.addView(label(
                "Next heartbeat target: " + formatTime(nextHeartbeat) + " (approx.; Android may defer background work)",
                11f,
                muted
            ))
        }
        status.addView(label(
            if (cfg.lastError.isBlank()) "Last error: None" else "Last error: " + cfg.lastError,
            12f,
            if (cfg.lastError.isBlank()) muted else red
        ))
        status.addView(label("Heartbeat interval: every " + cfg.heartbeatMinutes + " minute(s)", 12f, muted))
        status.addView(label(
            if (cfg.lastHeartbeat.isBlank()) "Last successful handshake: Not yet recorded"
            else "Last successful handshake: " + formatServerTime(cfg.lastHeartbeat),
            12f,
            green,
            true
        ))
        button(status, "⟳  Sync now", true) { requestSync() }
        button(content, "✉  Open messages") {
            page = "Messages"
            messageTab = "Incoming"
            render()
            loadData()
        }
        val manual = card(content)
        title(manual, "Manual payment / recharge")
        manual.addView(label("Paste the complete bKash / Nagad payment SMS and submit for verification.", 12f, muted))
        button(manual, "৳  Manual Recharge", true) {
            page = "Manual"
            render()
        }
    }

    private fun manualPayment() {
        val paymentCard = card(content)
        title(paymentCard, "Manual SMS verification")
        paymentCard.addView(label("A guided, safe flow for verifying a customer payment.", 12f, muted))
        gap(paymentCard, 10)
        val steps = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(11), dp(10), dp(11))
            background = shape(bg, 12)
        }
        listOf("1  Gateway", "2  Paste SMS", "3  Verify").forEachIndexed { index, step ->
            steps.addView(label(step, 10f, if (index == 0) accent else muted, index == 0),
                LinearLayout.LayoutParams(0, -2, 1f))
        }
        paymentCard.addView(steps)
        gap(paymentCard, 8)

        val methods = listOf(
            "bKash Personal" to "bkash_personal",
            "bKash Merchant" to "bkash_merchant",
            "Nagad" to "nagad"
        )
        val provider = Spinner(this)
        provider.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, methods.map { it.first })
        paymentCard.addView(provider, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6); bottomMargin = dp(8) })

        paymentCard.addView(label("SMS content", 12f, muted, true))
        val smsContent = EditText(this).apply {
            hint = "Paste complete payment SMS here..."
            textSize = 14f
            setTextColor(fg)
            setHintTextColor(muted)
            gravity = Gravity.TOP or Gravity.START
            minLines = 5
            maxLines = 9
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = shape(bg, 10)
        }
        paymentCard.addView(smsContent, LinearLayout.LayoutParams(-1, dp(150)).apply { topMargin = dp(5); bottomMargin = dp(8) })
        val detectedProvider = label("Provider detection: paste a complete SMS to get a suggestion; confirm the gateway before submitting.", 11f, muted)
        paymentCard.addView(detectedProvider)
        val previewCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = shape(bg, 12)
        }
        previewCard.addView(label("LIVE PAYMENT PREVIEW  ·  NOT VERIFIED", 10f, accent, true))
        val previewText = label("Amount, customer reference and TrxID will appear here after pasting the SMS.", 11f, muted)
        previewText.setPadding(0, dp(5), 0, 0)
        previewCard.addView(previewText)
        paymentCard.addView(previewCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(9) })
        smsContent.addTextChangedListener(simpleWatcher { text ->
            previewText.text = if (text.isBlank()) {
                "Amount, customer reference and TrxID will appear here after pasting the SMS."
            } else paymentPreview(text)
            val lower = text.lowercase(Locale.ROOT)
            val suggestion = when {
                lower.contains("nagad") -> 2
                lower.contains("bkash") && (lower.contains("merchant") || lower.contains("payment received")) -> 1
                lower.contains("bkash") -> 0
                else -> -1
            }
            if (suggestion >= 0) {
                detectedProvider.text = "Suggested provider: ${methods[suggestion].first}  •  please confirm the selection"
                detectedProvider.setTextColor(accent)
                if (provider.selectedItemPosition != suggestion) provider.setSelection(suggestion)
            } else {
                detectedProvider.text = "Provider detection: no confident match; choose the gateway manually."
                detectedProvider.setTextColor(muted)
            }
        })

        val submit = Button(this).apply {
            text = "Submit & Verify Payment"
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.WHITE)
            background = shape(accent, 12)
        }
        paymentCard.addView(submit, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(5) })
        submit.setOnClickListener {
            val message = smsContent.text.toString().trim()
            if (cfg.baseUrl.isBlank() || cfg.token.isBlank() || cfg.deviceId.isBlank()) {
                Toast.makeText(this, "আগে Settings থেকে API connection configure করুন।", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            if (message.isBlank()) {
                smsContent.error = "সম্পূর্ণ SMS পেস্ট করুন"
                return@setOnClickListener
            }
            if (message.length > 2048) {
                smsContent.error = "SMS সর্বোচ্চ 2 KB হতে পারবে"
                return@setOnClickListener
            }
            val method = methods[provider.selectedItemPosition].second
            AlertDialog.Builder(this)
                .setTitle("Confirm payment details")
                .setMessage("Gateway: ${methods[provider.selectedItemPosition].first}\n\n${paymentPreview(message)}\n\nThese are local suggestions only. PHPNuxBill will perform the final provider, customer and duplicate-TrxID verification before any wallet credit.")
                .setNegativeButton("Edit", null)
                .setPositiveButton("Confirm & Verify") { _, _ ->
                    submit.isEnabled = false
                    submit.text = "Verifying..."
                    io.execute {
                        try {
                    val result = sendManualPayment(method, message)
                    runOnUiThread {
                        submit.isEnabled = true
                        submit.text = "Submit & Verify Payment"
                        val outcome = result.optString("outcome", "unknown")
                        val amount = result.optDouble("amount", 0.0)
                        val reference = result.optString("reference", "")
                        val trxid = result.optString("transaction_id", "")
                        val packageRenewed = result.optBoolean("customer_renewed", false)
                        val renewalInvoice = result.optString("renewal_invoice", "")
                        val renewalMessage = if (packageRenewed) "প্যাকেজ রিনিউ হয়েছে। Invoice: $renewalInvoice" else "টাকা Customer Wallet-এ যোগ হয়েছে। এই মুহূর্তে package renew হয়নি—active package বা পর্যাপ্ত wallet balance না থাকলে Auto Renewal পরে হবে।"
                        val detail = when (outcome) {
                            "credited" -> "পেমেন্ট যাচাই হয়েছে।\nReference: $reference\nAmount: Tk ${String.format(Locale.US, "%.2f", amount)}\nTrxID: $trxid\n$renewalMessage"
                            "duplicate" -> "এই TrxID আগে ব্যবহার হয়েছে। দ্বিতীয়বার কোনো টাকা যোগ করা হয়নি।\nTrxID: $trxid"
                            "unverified" -> "SMS গ্রহণ করা হয়েছে, কিন্তু Reference/Customer যাচাই হয়নি। কোনো টাকা যোগ করা হয়নি। Admin panel-এ পরীক্ষা করুন।"
                            "review", "failed" -> "পেমেন্টটি review প্রয়োজন। নিরাপত্তার জন্য আবার credit করা হয়নি। Admin panel-এর payment log পরীক্ষা করুন।\nTrxID: $trxid"
                            else -> "পেমেন্টের অবস্থা: $outcome"
                        }
                        AlertDialog.Builder(this)
                            .setTitle(if (outcome == "credited") "Payment verified" else "Payment result")
                            .setMessage(detail)
                            .setPositiveButton("OK", null)
                            .show()
                        requestSync()
                    }
                } catch (error: Exception) {
                    runOnUiThread {
                        submit.isEnabled = true
                        submit.text = "Submit & Verify Payment"
                        AlertDialog.Builder(this)
                            .setTitle("Submission failed")
                            .setMessage(error.message ?: "Server connection failed. Try again.")
                            .setPositiveButton("OK", null)
                            .show()
                    }
                        }
                    }
                }
                .show()
        }
        button(paymentCard, "Back to Dashboard") {
            page = "Home"
            render()
        }
        val note = card(content)
        title(note, "Important")
        note.addView(label("শুধু আসল provider SMS হুবহু পেস্ট করবেন। Reference, Amount বা TrxID না মিললে wallet credit হবে না। একই TrxID দ্বিতীয়বার গ্রহণ করা হবে না।", 12f, muted))
    }

    private fun paymentPreview(message: String): String {
        fun extract(pattern: String): String = Regex(pattern, RegexOption.IGNORE_CASE).find(message)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val amount = extract("(?:Tk|BDT|৳)\\s*([0-9,]+(?:\\.[0-9]{1,2})?)")
        val reference = extract("\\bRef(?:erence)?\\s*[:\\-]?\\s*([A-Za-z0-9_.-]+)")
        val trxId = extract("\\bTrx\\s*ID\\s*[:\\-]?\\s*([A-Za-z0-9]+)")
        val sender = extract("\\bfrom\\s+(\\+?[0-9]{10,14})")
        return "Amount: ${amount.ifBlank { "Not detected" }}\nCustomer reference: ${reference.ifBlank { "Not detected" }}\nTrxID: ${trxId.ifBlank { "Not detected" }}\nSender: ${sender.ifBlank { "Not detected" }}"
    }

    private fun manualPinnedFactory(): javax.net.ssl.SSLSocketFactory {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(null as KeyStore?) }
        val systemTrust = factory.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull() ?: error("System trust manager unavailable")
        val pins = CertificatePins.configuredPins()
        if (pins.isEmpty()) error("No TLS SPKI pins configured")
        val trust = object : X509TrustManager {
            override fun getAcceptedIssuers(): Array<X509Certificate> = systemTrust.acceptedIssuers
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) { throw CertificateException("Client certificate not expected") }
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                systemTrust.checkServerTrusted(chain, authType)
                val cert = chain.firstOrNull() ?: throw CertificateException("Missing server certificate")
                if (!CertificatePins.matches(cert, pins)) throw CertificateException("VPS SPKI pin mismatch")
            }
        }
        return SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), SecureRandom()) }.socketFactory
    }

    private fun sendManualPayment(method: String, message: String): JSONObject {
        val url = URL(cfg.baseUrl.trimEnd('/') + "/manual-payment")
        val connection = url.openConnection() as HttpURLConnection
        if (connection is HttpsURLConnection) {
            connection.sslSocketFactory = manualPinnedFactory()
            val verifier = HttpsURLConnection.getDefaultHostnameVerifier()
            connection.hostnameVerifier = HostnameVerifier { host, session -> verifier.verify(host, session) }
        }
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15000
            connection.readTimeout = 20000
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer ${cfg.token}")
            connection.setRequestProperty("X-Installation-ID", cfg.installationId)
            connection.setRequestProperty("X-App-Version", BuildConfig.VERSION_NAME)
            connection.setRequestProperty("X-App-Version-Code", BuildConfig.VERSION_CODE.toString())
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Content-Type", "application/json")
            val body = JSONObject().put("device_id", cfg.deviceId).put("payment_method", method).put("message", message)
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
            val response = JSONObject(responseText)
            if (code !in 200..299) throw IOException(response.optString("error", "HTTP $code"))
            if (!response.optBoolean("success")) throw IOException(response.optString("error", "Payment verification failed"))
            return response
        } finally {
            connection.disconnect()
        }
    }

    private fun messages() {
        val switch = card(content)
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Incoming" to "✉", "Outgoing" to "➤").forEach { item ->
            val tab = item.first
            val icon = item.second
            tabs.addView(TextView(this).apply {
                text = icon + "  " + tab
                gravity = Gravity.CENTER
                textSize = 13f
                setTextColor(if (messageTab == tab) Color.WHITE else fg)
                background = shape(if (messageTab == tab) accent else bg, 10)
                setPadding(dp(10), dp(12), dp(10), dp(12))
                setOnClickListener {
                    messageTab = tab
                    inPage = 1
                    outPage = 1
                    render()
                    loadData()
                }
            }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(6) })
        }
        switch.addView(tabs)

        val filters = card(content)
        title(filters, "Search and date filter")
        val search = field(filters, "Phone number or status", searchDraft)
        button(filters, "Apply search") {
            searchDraft = search.text.toString().trim()
            appliedSearch = searchDraft
            inPage = 1
            outPage = 1
            loadData()
        }
        val dateText = if (filterDateStart == null) "All dates" else
            SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(filterDateStart!!))
        button(filters, "Date: " + dateText + "  •  Choose date") { chooseFilterDate() }
        if (filterDateStart != null) button(filters, "Clear date filter") {
            filterDateStart = null
            filterDateEnd = null
            inPage = 1
            outPage = 1
            loadData()
        }
        if (appliedSearch.isNotBlank() || filterDateStart != null) button(filters, "Reset all filters") {
            searchDraft = ""
            appliedSearch = ""
            filterDateStart = null
            filterDateEnd = null
            inPage = 1
            outPage = 1
            loadData()
        }

        val listCard = card(content)
        if (messageTab == "Incoming") {
            title(listCard, "Incoming SMS")
            listCard.addView(label(incomingTotal.toString() + " messages match", 11f, muted))
            if (incomingRows.isEmpty()) {
                val fresh = incomingTotal == 0 && appliedSearch.isBlank() && filterDateStart == null
                emptyState(
                    listCard,
                    if (fresh) "No incoming SMS yet" else "No matching messages",
                    if (fresh) "Incoming messages received by this SIM will appear here."
                    else "Try a different phone number, status or date range, or reset the filters."
                )
            }
            incomingRows.forEach { message ->
                gap(listCard, 9)
                val header = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                header.addView(label(message.sender, 13f, accent, true), LinearLayout.LayoutParams(0, -2, 1f))
                compactAction(header, "⋮  Action") { showIncomingActions(message) }
                listCard.addView(header)
                listCard.addView(label(message.body, 14f, fg).apply {
                    setPadding(0, dp(7), 0, dp(8))
                    setOnClickListener {
                        val date = DateFormat.getDateTimeInstance().format(Date(message.receivedAt))
                        AlertDialog.Builder(this@MainActivity)
                            .setTitle("Incoming message")
                            .setMessage("Sender: ${message.sender}\nReceived: $date\nServer sync: ${if (message.uploaded) "Accepted" else "Pending upload"}\n\n${message.body}")
                            .setPositiveButton("Close", null)
                            .setNeutralButton("Actions") { _, _ -> showIncomingActions(message) }
                            .show()
                    }
                })
                listCard.addView(label(DateFormat.getDateTimeInstance().format(Date(message.receivedAt)) + "  •  " + if (message.uploaded) "Synced" else "Waiting to sync", 10f, if (message.uploaded) green else muted))
            }
            pager(listCard, inPage, incomingTotal, PAGE_SIZE) {
                inPage = it
                loadData()
            }
        } else {
            title(listCard, "Outgoing SMS")
            listCard.addView(label(outgoingTotal.toString() + " messages match", 11f, muted))
            if (outgoingRows.isEmpty()) {
                val fresh = outgoingTotal == 0 && appliedSearch.isBlank() && filterDateStart == null
                emptyState(
                    listCard,
                    if (fresh) "No outgoing SMS yet" else "No matching messages",
                    if (fresh) "Messages queued for sending will appear here with delivery status."
                    else "Try a different phone number, status or date range, or reset the filters."
                )
            }
            outgoingRows.forEach { message ->
                gap(listCard, 9)
                val header = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                header.addView(label(
                    message.phone + "  •  " + statusLabel(message.status),
                    13f,
                    statusColor(message.status),
                    true
                ), LinearLayout.LayoutParams(0, -2, 1f))
                compactAction(header, "⋮  Action") { showOutgoingActions(message) }
                listCard.addView(header)
                listCard.addView(label(message.body, 14f, fg).apply {
                    setPadding(0, dp(7), 0, dp(8))
                    setOnClickListener { showOutgoingActions(message) }
                })
                listCard.addView(label(DateFormat.getDateTimeInstance().format(Date(message.createdAt)) + "  •  ${message.sendAttempts} attempt(s)  •  Updated: ${if (message.updatedAt > 0) formatTime(message.updatedAt) else "Not recorded"}", 10f, muted))
                if (message.status == "failed") {
                    val reasons = GatewayStore(applicationContext).use { it.partFailureReasons(message.id) }
                    listCard.addView(label("Failure: ${reasons.joinToString("; ").ifBlank { "No definitive modem reason recorded" }}. Check SIM balance, signal and SMS service.", 11f, red))
                }
            }
            pager(listCard, outPage, outgoingTotal, PAGE_SIZE) {
                outPage = it
                loadData()
            }
        }
        button(content, "⟳  Sync now") { requestSync() }
    }


    private fun copyMessageText(text: String) {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("SMS message", text))
        Toast.makeText(this, "Message copied", Toast.LENGTH_SHORT).show()
    }

    private fun showIncomingActions(message: IncomingSms) {
        val date = DateFormat.getDateTimeInstance().format(Date(message.receivedAt))
        AlertDialog.Builder(this)
            .setTitle("Incoming SMS actions")
            .setItems(arrayOf("Sync gateway now", "Copy message", "Copy sender", "Share message", "View details", "Delete local copy")) { _, which ->
                when (which) {
                    0 -> syncMessageAction("Incoming", message.id.toString())
                    1 -> copyMessageText(message.body)
                    2 -> copyMessageText(message.sender)
                    3 -> shareMessage(message.body)
                    4 -> AlertDialog.Builder(this)
                        .setTitle("Incoming SMS details")
                        .setMessage("Local ID: ${message.id}\nSender: ${message.sender}\nReceived: $date\nServer sync: ${if (message.uploaded) "Accepted" else "Pending upload"}\n\nMessage:\n${message.body}")
                        .setPositiveButton("Close", null)
                        .show()
                    5 -> AlertDialog.Builder(this)
                        .setTitle("Delete local copy?")
                        .setMessage("This removes only this phone's local history row. It does not delete the server-side message or reverse any payment processing.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete") { _, _ ->
                            val deleted = GatewayStore(applicationContext).use { it.deleteIncomingLocalCopy(message.id) }
                            Toast.makeText(this, if (deleted) "Local copy deleted" else "Message was not found", Toast.LENGTH_SHORT).show()
                            loadData()
                        }
                        .show()
                }
            }
            .show()
    }

    private fun showOutgoingActions(message: OutgoingSummary) {
        val canRetry = message.status == "failed" &&
            GatewayStore(applicationContext).use { it.isManuallyRetryable(message.id) }
        val actions = mutableListOf("Sync gateway now", "Copy message", "Copy phone number", "Share message", "View details")
        if (canRetry) actions += "Retry after checking SIM balance"
        actions += "View retry history"
        val date = DateFormat.getDateTimeInstance().format(Date(message.createdAt))
        AlertDialog.Builder(this)
            .setTitle("Outgoing SMS actions")
            .setItems(actions.toTypedArray()) { _, which ->
                when (actions[which]) {
                    "Sync gateway now" -> syncMessageAction("Outgoing", message.id)
                    "Copy message" -> copyMessageText(message.body)
                    "Copy phone number" -> copyMessageText(message.phone)
                    "Share message" -> shareMessage("To: ${message.phone}\n${message.body}")
                    "View details" -> {
                        val parts = GatewayStore(applicationContext).use { it.partResults(message.id) }
                        val failureReasons = GatewayStore(applicationContext).use { it.partFailureReasons(message.id) }
                        val retryAt = if (message.retryAfter > System.currentTimeMillis()) formatTime(message.retryAfter) else "Not scheduled"
                        AlertDialog.Builder(this)
                            .setTitle("Outgoing SMS details")
                            .setMessage("Message ID: ${message.id}\nPhone: ${message.phone}\nStatus: ${statusLabel(message.status)}\nCreated: $date\nLast updated: ${if (message.updatedAt > 0) formatTime(message.updatedAt) else "Not recorded"}\nAttempts: ${message.sendAttempts}\nParts: ${message.partCount}  •  Success ${parts.first} / Failed ${parts.second} / Pending ${parts.third}\nServer status: ${if (message.statusReported) "Reported" else "Waiting to report"}\nSafe retry: ${if (message.retryable) "Allowed after confirmed failure" else "Blocked / not confirmed"}\nFailure reason: ${failureReasons.joinToString("; ").ifBlank { "None recorded" }}\nNext retry: $retryAt\n\nMessage:\n${message.body}")
                            .setPositiveButton("Close", null)
                            .show()
                    }
                    "View retry history" -> showOutgoingHistory(message)
                    "Retry after checking SIM balance" -> confirmManualRetry(message)
                }
            }
            .show()
    }

    private fun showOutgoingHistory(message: OutgoingSummary) {
        val events = GatewayStore(applicationContext).use { it.attemptHistory(message.id) }
        val body = if (events.isEmpty()) "No retry or delivery callback history is available for this message." else events.joinToString("\n\n") {
            "${formatTime(it.at)}  •  Attempt ${it.attempt}\n${it.event.replace('_', ' ')}\n${it.detail}"
        }
        AlertDialog.Builder(this)
            .setTitle("SMS retry history")
            .setMessage(body)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun syncMessageAction(direction: String, messageId: String) {
        requestSync()
        Toast.makeText(
            this,
            "$direction message $messageId: gateway sync queued (pending messages and statuses will sync)",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun shareMessage(text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, "Share SMS message"))
    }

    private fun confirmManualRetry(message: OutgoingSummary) {
        AlertDialog.Builder(this)
            .setTitle("Retry this SMS?")
            .setMessage("Check that the SIM has sufficient balance and service. The message will be queued again. Do not retry if you are unsure whether it was already delivered.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Retry") { _, _ ->
                val queued = GatewayStore(applicationContext).use { it.manuallyRetryFailed(message.id) }
                if (queued) {
                    Toast.makeText(this, "SMS queued for retry", Toast.LENGTH_SHORT).show()
                    requestSync()
                    loadData()
                } else Toast.makeText(this, "This SMS is not safe to retry", Toast.LENGTH_LONG).show()
            }
            .show()
    }

    private fun chooseFilterDate() {
        val calendar = Calendar.getInstance()
        if (filterDateStart != null) calendar.timeInMillis = filterDateStart!!
        DatePickerDialog(this, { _, year, month, day ->
            val selected = Calendar.getInstance().apply {
                set(year, month, day, 0, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }
            filterDateStart = selected.timeInMillis
            filterDateEnd = selected.apply { add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis
            inPage = 1
            outPage = 1
            loadData()
        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun pager(parent: LinearLayout, current: Int, total: Int, size: Int, onPage: (Int) -> Unit) {
        val pages = ((total + size - 1) / size).coerceAtLeast(1)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun small(text: String, enabled: Boolean, click: () -> Unit) {
            row.addView(TextView(this).apply {
                this.text = text
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(if (enabled) accent else muted)
                setPadding(dp(8), dp(12), dp(8), dp(12))
                setOnClickListener { if (enabled) click() }
            }, LinearLayout.LayoutParams(0, dp(42), 1f))
        }
        small("‹ Previous", current > 1) { onPage(current - 1) }
        row.addView(label("Page " + current + " / " + pages, 11f, muted), LinearLayout.LayoutParams(0, -2, 1f).apply {
            gravity = Gravity.CENTER
        })
        small("Next ›", current < pages) { onPage(current + 1) }
        parent.addView(row)
    }

    private fun settings() {
        if (settingsCategory == null) {
            settingsCategoryCard("Device & SIM", "Permissions, SIM selection and appearance", "DEVICE")
            settingsCategoryCard("Privacy", "Choose which incoming SMS senders are accepted", "PRIVACY")
            settingsCategoryCard("Server connection", "HTTPS API URL, device token and device ID", "CONNECTION")
            settingsCategoryCard("Diagnostics", "Device ownership, SIM information and safe diagnostics", "DIAGNOSTICS")
            settingsCategoryCard("Reliability", "Background operation, heartbeat and sync", "RELIABILITY")
            settingsCategoryCard("Maintenance", "Automatic updates and installed app version", "MAINTENANCE")
            return
        }
        if (settingsCategory == "DEVICE") {
            permissionSetupCard(content)
            settingsSection("DEVICE")
        val sim = card(content)
        title(sim, "▣  SIM Management")
        if (carriers.isEmpty()) sim.addView(label("No active SIM detected. Grant Phone permission and check SIM cards.", 12f, muted))
        carriers.forEachIndexed { index, carrier ->
            val service = simServiceStates().getOrNull(index) ?: "Service state unavailable"
            sim.addView(label("SIM " + (index + 1) + "  •  " + carrier + "  •  " + service, 13f, if (service == "In service") green else muted))
        }
        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            carriers.mapIndexed { index, carrier -> "SIM " + (index + 1) + " — " + carrier }.ifEmpty { listOf("No SIM detected") }
        )
        val selectedIndex = subIds.indexOf(cfg.subscriptionId)
        if (selectedIndex >= 0) spinner.setSelection(selectedIndex)
        sim.addView(spinner)
        button(sim, "Save outgoing SIM", true) {
            cfg.subscriptionId = subIds.getOrNull(spinner.selectedItemPosition) ?: -1
            Toast.makeText(this, "Outgoing SIM saved", Toast.LENGTH_SHORT).show()
        }
        sim.addView(label("No automatic SIM fallback. The selected subscription is used for queued outgoing SMS.", 11f, muted))

        }
        if (settingsCategory == "DEVICE") {
        val appearance = card(content)
        title(appearance, "Appearance")
        appearance.addView(Switch(this).apply {
            text = "Dark theme"
            textSize = 13f
            setTextColor(fg)
            isChecked = dark
            setOnCheckedChangeListener { _, value ->
                dark = value
                cfg.darkTheme = value
                delegate.localNightMode = if (value) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
            }
        })

        }
        if (settingsCategory == "PRIVACY") {
        settingsSection("PRIVACY")
        val privacy = card(content)
        title(privacy, "Incoming SMS sender allowlist")
        privacy.addView(label("Only messages from these senders are saved locally and uploaded. PHPNuxBill may add configured senders during handshake.", 11f, muted))
        val allowlist = field(privacy, GatewayConfig.DEFAULT_SENDERS, allowlistDraft ?: cfg.senderAllowlist)
        allowlist.addTextChangedListener(simpleWatcher { allowlistDraft = it })
        button(privacy, "Save sender allowlist", true) {
            cfg.senderAllowlist = allowlist.text.toString()
            allowlistDraft = cfg.senderAllowlist
            Toast.makeText(this, "Sender allowlist saved", Toast.LENGTH_SHORT).show()
        }

        }
        if (settingsCategory == "CONNECTION") {
        settingsSection("CONNECTION")
        val api = card(content)
        title(api, "PHPNuxBill API connection")
        api.addView(label("API URL (HTTPS)", 11f, muted))
        val url = field(api, "https://your-server.example/api/sms-gateway/v1", apiUrlDraft ?: cfg.baseUrl)
        url.addTextChangedListener(simpleWatcher { apiUrlDraft = it })
        api.addView(label("Device token", 11f, muted))
        val token = field(api, "Device token", tokenDraft ?: cfg.token, true)
        token.addTextChangedListener(simpleWatcher { tokenDraft = it })
        api.addView(label("Device ID", 11f, muted))
        val device = field(api, "Device ID", deviceIdDraft ?: cfg.deviceId)
        device.addTextChangedListener(simpleWatcher { deviceIdDraft = it })
        button(api, "Save API settings", true) {
            val urlValue = url.text.toString().trim()
            val tokenValue = token.text.toString().trim()
            val deviceValue = device.text.toString().trim()
            val parsed = Uri.parse(urlValue)
            when {
                parsed.scheme != "https" || parsed.host.isNullOrBlank() ->
                    Toast.makeText(this, "Enter a valid HTTPS API URL.", Toast.LENGTH_LONG).show()
                tokenValue.length < 20 ->
                    Toast.makeText(this, "Device token must be at least 20 characters.", Toast.LENGTH_LONG).show()
                deviceValue.isBlank() ->
                    Toast.makeText(this, "Device ID is required.", Toast.LENGTH_LONG).show()
                else -> {
                    cfg.baseUrl = urlValue
                    cfg.token = tokenValue
                    cfg.deviceId = deviceValue
                    apiUrlDraft = cfg.baseUrl
                    tokenDraft = cfg.token
                    deviceIdDraft = cfg.deviceId
                    GatewaySyncScheduler.enqueueNow(this)
                    Toast.makeText(this, "API settings saved", Toast.LENGTH_SHORT).show()
                }
            }
        }

        }
        if (settingsCategory == "DIAGNOSTICS") {
        settingsSection("DEVICE INFORMATION")
        val diagnostics = card(content)
        title(diagnostics, "Diagnostics")
        diagnostics.addView(label("Installation ID: " + cfg.installationId, 11f, muted))
        diagnostics.addView(label("Server-assigned owner: " + cfg.deviceOwnerLabel, 11f, muted))
        if (subIds.isEmpty()) diagnostics.addView(label("No subscription IDs available.", 11f, muted))
        else subIds.forEachIndexed { index, id ->
            diagnostics.addView(label("SIM " + (index + 1) + " subscription ID: " + id, 11f, muted))
        }

        }
        if (settingsCategory == "RELIABILITY") {
        settingsSection("RELIABILITY")
        val system = card(content)
        title(system, "Background & sync")
        system.addView(label("Heartbeat interval is controlled by PHPNuxBill Admin → Settings → App. Current server interval: " + cfg.heartbeatMinutes + " minute(s).", 12f, muted))
        button(system, "⟳  Sync / handshake now") { requestSync() }
        button(system, "Export sanitized diagnostics") { exportSanitizedDiagnostics() }
        button(system, "Allow background operation") {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + packageName)))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + packageName)))
            }
        }
        system.addView(label("Xiaomi/MIUI: enable Autostart and set Battery saver to No restrictions. Android may defer background work under power-saving policies.", 11f, muted))

        }
        if (settingsCategory == "MAINTENANCE") {
        settingsSection("MAINTENANCE")
        val updates = card(content)
        title(updates, "App updates")
        updates.addView(Switch(this).apply {
            text = "Automatic updates (Wi-Fi / unmetered only)"
            textSize = 13f
            setTextColor(fg)
            isChecked = cfg.autoUpdatesEnabled
            setOnCheckedChangeListener { _, enabled ->
                cfg.autoUpdatesEnabled = enabled
                GitHubUpdateScheduler.start(this@MainActivity)
                Toast.makeText(this@MainActivity, if (enabled) "Automatic updates enabled" else "Automatic updates paused", Toast.LENGTH_SHORT).show()
            }
        })
        updates.addView(label("Installed version: " + (packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown"), 12f, muted))
        updates.addView(label("Automatic update downloads require an unmetered network.", 11f, muted))
        button(updates, "Check for updates now", true) {
            val connectivity = getSystemService(ConnectivityManager::class.java)
            if (connectivity.isActiveNetworkMetered) {
                AlertDialog.Builder(this)
                    .setTitle("Use mobile data?")
                    .setMessage("Downloading an app update may use mobile data. Continue?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Download") { _, _ ->
                        GitHubUpdateScheduler.checkNow(this, true)
                        Toast.makeText(this, "Update check queued", Toast.LENGTH_SHORT).show()
                    }
                    .show()
            } else {
                GitHubUpdateScheduler.checkNow(this, false)
                Toast.makeText(this, "Update check queued", Toast.LENGTH_SHORT).show()
            }
        }

        val about = card(content)
        about.addView(label("JM SMS Gateway  •  v" + (packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown"), 13f, fg, true))
        about.addView(label("Independent PHPNuxBill SIM gateway.", 11f, muted))
        }
    }

    private fun settingsCategoryTitle(key: String): String = when (key) {
        "DEVICE" -> "Device & SIM"
        "PRIVACY" -> "Privacy"
        "CONNECTION" -> "Server connection"
        "DIAGNOSTICS" -> "Diagnostics"
        "RELIABILITY" -> "Reliability"
        "MAINTENANCE" -> "Maintenance"
        else -> "Settings"
    }

    private fun settingsCategoryCard(titleText: String, description: String, key: String) {
        val item = card(content)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val textColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        textColumn.addView(label(titleText, 15f, fg, true))
        textColumn.addView(label(description, 11f, muted))
        row.addView(textColumn, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(label("›", 25f, accent, true))
        item.addView(row)
        item.setOnClickListener {
            settingsCategory = key
            render()
        }
    }

    private fun settingsSection(name: String) {
        val heading = label(name, 10f, accent, true).apply {
            letterSpacing = 1.25f
            setPadding(dp(4), dp(7), dp(4), dp(7))
        }
        content.addView(heading)
    }

    private fun simpleWatcher(onChanged: (String) -> Unit) = object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
            onChanged(s?.toString().orEmpty())
        }
        override fun afterTextChanged(s: android.text.Editable?) = Unit
    }

    private fun exportSanitizedDiagnostics() {
        val version = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown" } catch (_: Exception) { "unknown" }
        val batteryExempt = if (android.os.Build.VERSION.SDK_INT >= 23) getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(packageName) else true
        val text = buildString {
            appendLine("JM SMS Gateway diagnostics")
            appendLine("App version: $version")
            appendLine("Android: ${android.os.Build.VERSION.RELEASE} (SDK ${android.os.Build.VERSION.SDK_INT})")
            appendLine("API configured: ${cfg.baseUrl.isNotBlank() && cfg.token.isNotBlank() && cfg.deviceId.isNotBlank()}")
            appendLine("Validated network: ${hasValidatedNetwork()}")
            appendLine("Active SIM subscriptions: ${subIds.size}")
            appendLine("SIM carriers: ${carriers.size}")
            appendLine("Heartbeat interval: ${cfg.heartbeatMinutes} minute(s)")
            appendLine("Automatic updates enabled: ${cfg.autoUpdatesEnabled}")
            appendLine("Last sync attempt: ${if (cfg.lastSyncAttempt > 0) formatTime(cfg.lastSyncAttempt) else "Not recorded"}")
            appendLine("Last successful sync: ${if (cfg.lastSyncSuccessAt > 0) formatTime(cfg.lastSyncSuccessAt) else "Not recorded"}")
            appendLine("Sync error present: ${cfg.lastError.isNotBlank()} (details intentionally withheld)")
            appendLine("Battery optimization exemption: $batteryExempt")
            appendLine("Receive SMS permission: ${permissionGranted(Manifest.permission.RECEIVE_SMS)}")
            appendLine("Send SMS permission: ${permissionGranted(Manifest.permission.SEND_SMS)}")
            appendLine("Phone permission: ${permissionGranted(Manifest.permission.READ_PHONE_STATE)}")
            appendLine("Notifications permission: ${if (android.os.Build.VERSION.SDK_INT >= 33) permissionGranted(Manifest.permission.POST_NOTIFICATIONS) else "Not required"}")
            appendLine("Outgoing status counts: ${outgoingStateCounts.toSortedMap()}")
            appendLine("Incoming pending upload count: ${counts.first}")
            appendLine("Privacy: no SMS bodies, phone numbers, device token, device ID, installation ID or raw server error included.")
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "JM SMS Gateway diagnostics")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, "Share sanitized diagnostics"))
    }

    private fun requestSync() {
        GatewaySyncScheduler.enqueueNow(this)
        val message = if (hasValidatedNetwork()) "Sync requested" else "Offline / no network — sync queued until connection returns"
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun hasValidatedNetwork(): Boolean {
        val manager = getSystemService(ConnectivityManager::class.java)
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun statusLabel(status: String) = when (status) {
        "submitted_to_sim" -> "SIM-এ জমা হয়েছে"
        "sent" -> "পাঠানো হয়েছে"
        "failed" -> "ব্যর্থ — Retry প্রয়োজন"
        "queued" -> "অপেক্ষায়"
        else -> status
    }

    private fun statusColor(status: String) = when (status) {
        "sent" -> green
        "failed" -> red
        "submitted_to_sim" -> accent
        else -> muted
    }

    private fun formatTime(value: Long): String =
        SimpleDateFormat("dd MMM yyyy, hh:mm:ss a", Locale.getDefault()).format(Date(value))

    private fun formatServerTime(value: String): String = try {
        Instant.parse(value).atZone(ZoneId.of("Asia/Dhaka"))
            .format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm:ss a", Locale.getDefault())) + " (BDT)"
    } catch (_: Exception) {
        value
    }

    private fun requiredRuntimePermissions(): List<String> = listOf(
        Manifest.permission.RECEIVE_SMS,
        Manifest.permission.SEND_SMS,
        Manifest.permission.READ_PHONE_STATE
    )

    private fun allRuntimePermissions(): List<String> = requiredRuntimePermissions() +
        if (android.os.Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()

    private fun permissionGranted(permission: String): Boolean =
        checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** Explain why access is needed before Android displays its permission prompt. */
    private fun askPermissions() {
        val missing = allRuntimePermissions().filterNot(::permissionGranted)
        if (missing.isEmpty()) return
        val setupState = getSharedPreferences("gateway_setup_state", MODE_PRIVATE)
        if (setupState.getBoolean("permission_intro_shown", false)) return
        setupState.edit().putBoolean("permission_intro_shown", true).apply()
        AlertDialog.Builder(this)
            .setTitle("Set up JM SMS Gateway")
            .setMessage(
                "Allow SMS receive and send so this phone can receive incoming SMS and send queued messages. " +
                    "Phone permission is used only to detect your SIM cards and select the outgoing SIM. " +
                    (if (android.os.Build.VERSION.SDK_INT >= 33) "Notifications let you see gateway status. " else "") +
                    "Android will ask you to approve each permission."
            )
            .setNegativeButton("Not now", null)
            .setPositiveButton("Continue") { _, _ -> requestMissingPermissions() }
            .show()
    }

    private fun requestMissingPermissions() {
        val missing = allRuntimePermissions().filterNot(::permissionGranted)
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 10)
    }

    private fun permissionSetupCard(parent: LinearLayout) {
        val batteryExempt = if (android.os.Build.VERSION.SDK_INT >= 23) {
            getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        } else true
        val missingRequired = requiredRuntimePermissions().any { !permissionGranted(it) }
        val missingOptional = android.os.Build.VERSION.SDK_INT >= 33 && !permissionGranted(Manifest.permission.POST_NOTIFICATIONS)
        if (!missingRequired && !missingOptional && batteryExempt) {
            val ready = card(parent)
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(TextView(this).apply {
                text = "✓"
                textSize = 20f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(green)
                gravity = Gravity.CENTER
                background = shape(if (dark) Color.rgb(27, 55, 58) else Color.rgb(230, 246, 239), 12)
                setPadding(dp(10), dp(5), dp(10), dp(5))
            })
            val details = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(11), 0, 0, 0) }
            details.addView(label("Device is ready", 14f, fg, true))
            details.addView(label("Permissions granted  ·  Background unrestricted", 11f, green))
            row.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
            ready.addView(row)
            button(ready, "Manage Android permissions") {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + packageName)))
            }
            return
        }
        val setup = card(parent)
        title(setup, "Android permission setup")
        setup.addView(label(
            "Required for SMS sending, incoming SMS forwarding and SIM selection. Permissions are requested by Android; you stay in control.",
            11f, muted
        ))

        fun permissionRow(title: String, permission: String, required: Boolean) {
            val granted = permissionGranted(permission)
            setup.addView(label(
                title + "  •  " + if (granted) "Granted" else if (required) "Required" else "Optional",
                13f,
                if (granted) green else if (required) red else muted,
                true
            ))
        }

        permissionRow("Receive SMS", Manifest.permission.RECEIVE_SMS, true)
        permissionRow("Send SMS", Manifest.permission.SEND_SMS, true)
        permissionRow("Phone / SIM information", Manifest.permission.READ_PHONE_STATE, true)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            permissionRow("Notifications", Manifest.permission.POST_NOTIFICATIONS, false)
        } else {
            setup.addView(label("Notifications  •  Android 13+ permission not needed on this phone", 11f, muted))
        }

        if (missingRequired || missingOptional) {
            button(setup, "Grant Android permissions", true) { requestMissingPermissions() }
        } else {
            setup.addView(label("All required Android permissions are granted.", 12f, green, true))
        }
        button(setup, "Open Android app permission settings") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + packageName)))
        }
        setup.addView(label(
            "Background battery access  •  " + if (batteryExempt) "Unrestricted" else "Not exempt (recommended for reliable background sync)",
            12f, if (batteryExempt) green else muted
        ))
        button(setup, "Allow background operation") {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + packageName)))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + packageName)))
            }
        }
        setup.addView(label(
            "Xiaomi/MIUI: also enable Autostart and set Battery saver to No restrictions in system settings. These are manual system controls, not Android runtime permissions.",
            11f, muted
        ))
    }

    @Suppress("DEPRECATION")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 10) return
        loadSims()
        val deniedRequired = requiredRuntimePermissions().filterNot(::permissionGranted)
        val message = if (deniedRequired.isEmpty()) {
            "Required permissions granted"
        } else {
            "Some required permissions are still denied. Use Android app permission settings to allow them."
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        render()
    }

    private fun simServiceStates(): List<String> {
        if (!permissionGranted(Manifest.permission.READ_PHONE_STATE)) return emptyList()
        val manager = getSystemService(TelephonyManager::class.java)
        return subIds.map { subscriptionId ->
            try {
                val state = manager.createForSubscriptionId(subscriptionId).serviceState?.state
                when (state) {
                    ServiceState.STATE_IN_SERVICE -> "In service"
                    ServiceState.STATE_OUT_OF_SERVICE -> "Out of service"
                    ServiceState.STATE_EMERGENCY_ONLY -> "Emergency only"
                    ServiceState.STATE_POWER_OFF -> "Radio off"
                    else -> "Service state unavailable"
                }
            } catch (_: SecurityException) { "Permission restricted" }
            catch (_: Exception) { "Service state unavailable" }
        }
    }

    private fun loadSims() {
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return
        val info = try {
            getSystemService(SubscriptionManager::class.java).activeSubscriptionInfoList ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }
        subIds = info.map { it.subscriptionId }
        carriers = info.map { it.carrierName?.toString()?.takeIf(String::isNotBlank) ?: "Mobile network" }
    }

    @Deprecated("Use system back navigation")
    override fun onBackPressed() {
        if (page == "Settings" && settingsCategory != null) {
            settingsCategory = null
            render()
            return
        }
        super.onBackPressed()
    }

    override fun onResume() {
        super.onResume()
        if (::cfg.isInitialized) {
            loadSims()
            loadData(renderAfter = page != "Settings")
        }
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val PAGE_SIZE = 10
    }
}
