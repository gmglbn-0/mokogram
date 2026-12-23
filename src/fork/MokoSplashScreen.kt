package dev.mokogram

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.app.Activity
import android.os.Build
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.PathInterpolator

object MokoSplashScreen {
    private const val EXIT_DURATION_MS = 220L

    @JvmStatic
    fun install(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        activity.splashScreen.setOnExitAnimationListener { splashScreenView ->
            val iconView = splashScreenView.iconView
            val animators = ArrayList<Animator>(3)
            animators.add(
                ObjectAnimator.ofFloat(splashScreenView, View.ALPHA, 1f, 0f).apply {
                    interpolator = AccelerateInterpolator()
                }
            )
            if (iconView != null) {
                val scaleInterp = PathInterpolator(0.4f, 0f, 0.2f, 1f)
                animators.add(
                    ObjectAnimator.ofFloat(iconView, View.SCALE_X, 1f, 1.08f).apply {
                        interpolator = scaleInterp
                    }
                )
                animators.add(
                    ObjectAnimator.ofFloat(iconView, View.SCALE_Y, 1f, 1.08f).apply {
                        interpolator = scaleInterp
                    }
                )
            }
            AnimatorSet().apply {
                duration = EXIT_DURATION_MS
                playTogether(animators)
                addListener(object : AnimatorListenerAdapter() {
                    private var removed = false
                    private fun safeRemove() {
                        if (!removed) {
                            removed = true
                            splashScreenView.remove()
                        }
                    }

                    override fun onAnimationEnd(animation: Animator) = safeRemove()
                    override fun onAnimationCancel(animation: Animator) = safeRemove()
                })
                start()
            }
        }
    }
}
