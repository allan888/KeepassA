package com.lyy.keepassa.widgets

import android.content.Context
import android.util.AttributeSet
import androidx.coordinatorlayout.widget.CoordinatorLayout
import com.google.android.material.imageview.ShapeableImageView

/**
 * @Author laoyuyu
 * @Description
 * @Date 13:40 2024/9/10
 **/
class MainFloatActionButton(context: Context, attr: AttributeSet) :
  ShapeableImageView(context, attr), CoordinatorLayout.AttachedBehavior {

  override fun getBehavior(): CoordinatorLayout.Behavior<MainFloatActionButton> =
    MainFloatActionButtonBehavior()

  interface OnOperateCallback {
    // fun onShow(view: MainFloatActionButton)

    fun onHint(view: MainFloatActionButton)
  }

  var callback: OnOperateCallback? = null
}
