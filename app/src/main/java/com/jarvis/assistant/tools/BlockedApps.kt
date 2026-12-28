package com.jarvis.assistant.tools

object BlockedApps {
    private val BLOCKED_PACKAGE_PREFIXES = listOf(
        "com.google.android.apps.walletnfcrel",
        "com.google.android.apps.nbu.paisa.user",
        "com.samsung.android.spay",
        "com.paypal.",
        "com.venmo",
        "com.squareup.cash",
        "com.zellepay.",
        "net.one97.paytm",
        "com.phonepe.",
        "in.org.npci.upiapp",
        "com.mobikwik_new",
        "com.freecharge.",
        "com.revolut.",
        "com.transferwise.",
        "com.wise.",
        "com.monzo.",
        "com.n26.",
        "com.stripe.",
        "com.chase.",
        "com.bankofamerica.",
        "com.wf.wellsfargomobile",
        "com.citi.",
        "com.konylabs.capitalone",
        "uk.co.hsbc.",
        "com.barclays.",
        "com.snapwork.hdfc",
        "com.csam.icici.",
        "com.sbi.",
        "com.axis.mobile",
        "com.kotak.",
        "com.google.android.apps.authenticator2",
        "com.authy.authy",
        "com.duosecurity.duomobile",
        "com.azure.authenticator",
        "com.okta.android.auth",
        "org.fedorahosted.freeotp",
        "com.yubico.yubioath",
        "com.x8bit.bitwarden",
        "com.agilebits.onepassword",
        "com.onepassword.",
        "com.lastpass.lpandroid",
        "com.dashlane",
        "keepass2android.",
        "com.callpod.android_apps.keeper",
        "io.enpass.app",
        "com.nordpass.",
        "proton.android.pass",
        "com.roboform."
    )

    private val SUBSTRING_BLOCKED_KEYWORDS = listOf(
        "bank",
        "banking",
        "wallet",
        "paypal",
        "venmo",
        "cashapp",
        "cash app",
        "google pay",
        "samsung pay",
        "apple pay",
        "paytm",
        "phonepe",
        "razorpay",
        "revolut",
        "monzo",
        "bankofamerica",
        "wellsfargo",
        "citibank",
        "capitalone",
        "hsbc",
        "barclays",
        "hdfc",
        "icici",
        "axisbank",
        "kotak",
        "authenticator",
        "totp",
        "authy",
        "duomobile",
        "bitwarden",
        "1password",
        "onepassword",
        "lastpass",
        "dashlane",
        "keepass",
        "enpass",
        "nordpass",
        "proton pass",
        "roboform",
        "password manager",
        "passkey"
    )

    private val WORD_BOUNDARY_KEYWORDS = listOf(
        "zelle",
        "gpay",
        "bhim",
        "upi",
        "chase",
        "yono"
    )

    private val SENSITIVE_FIELD_REGEX =
        Regex("\\b(password|passcode|pin|cvv|cvc)\\b", RegexOption.IGNORE_CASE)

    private val RISKY_TAP_PHRASES = listOf(
        "confirm payment",
        "place order",
        "checkout",
        "purchase",
        "publish",
        "transfer",
        "unsend",
        "delete",
        "remove",
        "order",
        "send",
        "post",
        "pay",
        "buy",
        "book"
    )

    fun isBlockedApp(packageName: String?, appNameOrLabel: String?): Boolean {
        val pkg = packageName?.trim()?.lowercase().orEmpty()
        if (pkg == "com.jarvis.assistant" || pkg == "com.android.systemui") {
            return false
        }
        if (BLOCKED_PACKAGE_PREFIXES.any { pkg.startsWith(it) || pkg == it.trimEnd('.') }) {
            return true
        }

        val label = appNameOrLabel?.trim()?.lowercase().orEmpty()
        val combined = "$pkg $label"
        if (SUBSTRING_BLOCKED_KEYWORDS.any { combined.contains(it) }) {
            return true
        }
        return WORD_BOUNDARY_KEYWORDS.any { kw ->
            Regex("(^|[^a-z0-9])${Regex.escape(kw)}([^a-z0-9]|$)").containsMatchIn(combined)
        }
    }

    fun isBlockedTextInput(
        isPasswordField: Boolean,
        nodeLabel: String?,
        passedLabel: String?,
        viewId: String?,
        text: String
    ): Boolean {
        if (isPasswordField) return true
        if (!nodeLabel.isNullOrBlank() && SENSITIVE_FIELD_REGEX.containsMatchIn(nodeLabel)) return true
        if (!passedLabel.isNullOrBlank() && SENSITIVE_FIELD_REGEX.containsMatchIn(passedLabel)) return true
        if (!viewId.isNullOrBlank() && SENSITIVE_FIELD_REGEX.containsMatchIn(viewId)) return true
        return containsLuhnCardNumber(text)
    }

    fun isRiskyTapLabel(label: String): Boolean {
        val lower = label.trim().lowercase()
        if (lower.isEmpty()) return false
        return RISKY_TAP_PHRASES.any { phrase ->
            Regex("\\b${Regex.escape(phrase)}\\b").containsMatchIn(lower)
        }
    }

    fun containsLuhnCardNumber(text: String): Boolean {
        val candidateRegex = Regex("(?:\\d[\\s-]*){13,19}")
        for (match in candidateRegex.findAll(text)) {
            val digits = match.value.filter { it.isDigit() }
            if (digits.length in 13..19 && passesLuhn(digits)) {
                return true
            }
        }
        return false
    }

    private fun passesLuhn(digits: String): Boolean {
        var sum = 0
        var alternate = false
        for (i in digits.length - 1 downTo 0) {
            var n = digits[i] - '0'
            if (alternate) {
                n *= 2
                if (n > 9) n -= 9
            }
            sum += n
            alternate = !alternate
        }
        return sum % 10 == 0
    }
}
