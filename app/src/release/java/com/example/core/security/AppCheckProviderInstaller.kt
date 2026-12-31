package com.example.core.security

import android.content.Context
import android.util.Log
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

internal object AppCheckProviderInstaller {
    private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

    fun install(context: Context, tag: String) {
        val resId = context.resources.getIdentifier(
            RECAPTCHA_SITE_KEY_RES,
            "string",
            context.packageName
        )
        val siteKey = if (resId != 0) context.getString(resId).trim() else ""
        if (siteKey.isNotBlank()) {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                RecaptchaAppCheckProviderFactory.getInstance(siteKey)
            )
            Log.d(tag, "RecaptchaAppCheckProviderFactory installed.")
        } else {
            Log.e(tag, "recaptcha_site_key is blank or missing; release App Check provider was not installed.")
        }
    }
}
