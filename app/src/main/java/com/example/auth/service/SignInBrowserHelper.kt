package com.example.auth.service

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent

object SignInBrowserHelper {

  /**
   * Opens Google's official verification page using Chrome Custom Tabs (preferred)
   * with fallback to the system default browser. Strictly validates https/http schemes.
   */
  fun openVerificationPage(
    context: Context,
    fullSignInUrl: String,
    fallbackSignInUrl: String,
  ): Boolean {
    val targetUrl =
      listOf(fullSignInUrl, fallbackSignInUrl)
        .map { it.trim() }
        .firstOrNull { url ->
          val uri = runCatching { Uri.parse(url) }.getOrNull()
          uri != null &&
            (uri.scheme.equals("https", ignoreCase = true) ||
              uri.scheme.equals("http", ignoreCase = true)) &&
            !uri.host.isNullOrBlank()
        } ?: return false

    val parsedUri = Uri.parse(targetUrl)

    val customTabsLaunched =
      runCatching {
        val colors =
          CustomTabColorSchemeParams.Builder()
            .setToolbarColor(Color.parseColor("#0F0F0F"))
            .setNavigationBarColor(Color.parseColor("#0F0F0F"))
            .build()
        val intent =
          CustomTabsIntent.Builder()
            .setDefaultColorSchemeParams(colors)
            .setShowTitle(true)
            .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
            .build()
        intent.intent.addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY)
        intent.launchUrl(context, parsedUri)
      }.isSuccess

    if (customTabsLaunched) return true

    return runCatching {
      val fallbackIntent =
        Intent(Intent.ACTION_VIEW, parsedUri).apply {
          addCategory(Intent.CATEGORY_BROWSABLE)
        }
      context.startActivity(fallbackIntent)
    }.isSuccess
  }
}
