/*
 * Copyright (C) 2020 AriaLyy(https://github.com/AriaLyy/KeepassA)
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, you can obtain one at http://mozilla.org/MPL/2.0/.
 */


package com.lyy.keepassa.view

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.StyleSpan
import android.view.View
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.edit
import com.arialyy.frame.router.Routerfit
import com.arialyy.frame.util.AndroidUtils
import com.arialyy.frame.util.ResUtil
import com.lyy.keepassa.R
import com.lyy.keepassa.base.BaseDialog
import com.lyy.keepassa.base.Constance
import com.lyy.keepassa.databinding.DialogUpgradeBinding
import com.lyy.keepassa.router.ActivityRouter
import com.lyy.keepassa.router.DialogRouter
import com.lyy.keepassa.util.FingerprintUtil
import com.lyy.keepassa.util.KpaUtil
import com.lyy.keepassa.view.dialog.DonateDialog
import com.lyy.keepassa.view.fingerprint.FingerprintActivity
import com.lyy.keepassa.widget.DrawableTextView
import com.lyy.keepassa.widget.toPx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.IOException

/**
 * 版本升级对话框
 */
class UpgradeLogDialog : BaseDialog<DialogUpgradeBinding>() {
  private val scope = MainScope()

  override fun setLayoutId(): Int {
    return R.layout.dialog_upgrade
  }

  override fun initData() {
    super.initData()
    val assets = requireContext().assets
    val language = if (KpaUtil.isChina()) "zh_CN" else "en"
    val imageLabel = getString(R.string.version_log_image)
    scope.launch {
      val log = withContext(Dispatchers.IO) {
        val stream = try {
          assets.open("version_log/version_log_$language.md")
        } catch (e: IOException) {
          Timber.e(e)
          assets.open("version_log/version_log_en.md")
        }
        UpgradeLog(stream.bufferedReader().use { it.readText() }, imageLabel)
      }
      binding.tvContent.movementMethod = LinkMovementMethod.getInstance()
      binding.tvContent.text = renderLog(log)
    }
    binding.btEnter.setOnClickListener {
      dismiss()
    }
    binding.btDonate.setDrawable(
      DrawableTextView.LEFT,
      ResUtil.getSvgIcon(R.drawable.ic_favorite_24px, com.example.uiwidget.R.color.text_blue_color),
      16.toPx(),
      16.toPx()
    )
    binding.btDonate.setOnClickListener {
      DonateDialog().show()
    }
  }

  override fun onStart() {
    super.onStart()
    dialog?.window?.setLayout(360.toPx(), 600.toPx())
  }

  override fun dismiss() {
    super.dismiss()
    requireContext().getSharedPreferences(Constance.PRE_FILE_NAME, Context.MODE_PRIVATE)
      .edit {
        putInt(Constance.VERSION_CODE, AndroidUtils.getVersionCode(requireContext()))
      }
  }

  private fun renderLog(log: UpgradeLog): SpannableString {
    val text = SpannableString(log.text)
    for (range in log.headings) {
      text.setSpan(StyleSpan(Typeface.BOLD), range.first, range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    for ((range, url) in log.links) {
      val link = object : ClickableSpan() {
        override fun onClick(widget: View) {
          if (handlerUrlClick(url)) dismiss()
        }
      }
      text.setSpan(link, range.first, range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return text
  }

  private fun handlerUrlClick(url: String): Boolean {
    val uri = Uri.parse(url)
    if (uri.scheme == "route") {
      val activity = uri.getQueryParameter("activity")
      if (!activity.isNullOrEmpty()) {
        when (activity) {
          "FingerprintActivity" -> {
            if (FingerprintUtil.hasBiometricPrompt(requireContext())) {
              FingerprintActivity.toFingerprintActivity(requireActivity())
              return true
            }
          }
          "WebDavLoginDialog" -> {
            Routerfit.create(DialogRouter::class.java).showWebDavLoginDialog()
            return true
          }
          "SettingActivity" -> {
            val type = uri.getQueryParameter("type")
            when (type) {
              "db" -> {
                Routerfit.create(ActivityRouter::class.java, requireActivity()).toAppSetting(
                  opt = ActivityOptionsCompat.makeSceneTransitionAnimation(requireActivity())
                )
              }
              "app" -> {
                val scrollKey = uri.getQueryParameter("scrollKey")
                Routerfit.create(ActivityRouter::class.java, requireActivity()).toAppSetting(
                  opt = ActivityOptionsCompat.makeSceneTransitionAnimation(requireActivity()),
                  scrollKey = scrollKey
                )
              }
            }
            return true
          }
          "ime" -> {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            return true
          }
        }
      }
    } else {
      Timber.d("url = $url")
      startActivity(Intent(Intent.ACTION_VIEW).apply {
        data = Uri.parse(url)
      })
    }
    return false
  }

  override fun onDestroy() {
    super.onDestroy()
    scope.cancel()
  }
}
