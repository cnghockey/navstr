package app.vela.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import app.vela.R
import app.vela.core.data.RoadBadges.Badge
import app.vela.diag.shareFileIntent
import app.vela.ui.icons.drawOn
import app.vela.ui.theme.NavStrPurple
import app.vela.ui.theme.NavStrPurpleDark
import app.vela.ui.theme.NavStrPurpleLight
import java.io.File

/** A badge as a square picture, for a driver who wants to show it. It says what was done and
 *  carries no name, no date and no place. */
internal object RoadBadgePicture {
    private const val SIZE = 1080
    private const val WHITE = 0xFFFFFFFF.toInt()

    /** Blocking: draw [badge] and give the share sheet for it. */
    fun share(context: Context, badge: Badge): Intent {
        // cacheDir/export is a FileProvider path. One name for every badge, so none piles up.
        val file = File(File(context.cacheDir, "export").apply { mkdirs() }, "navstr-badge.png")
        file.outputStream().use { draw(context, badge).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val name = context.getString(RoadBadge.name(badge))
        val text = context.getString(R.string.road_badge_share_text, name, context.getString(RoadBadge.mine(badge)), NavStr.REPO)
        return shareFileIntent(context, file, "image/png", name, text, context.getString(R.string.road_badge_share))
    }

    private fun draw(context: Context, badge: Badge): Bitmap {
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val mid = SIZE / 2f
        c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 0f, SIZE.toFloat(), NavStrPurple.toArgb(), NavStrPurpleDark.toArgb(), Shader.TileMode.CLAMP) })
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawCircle(mid, 330f, 220f, fill.apply { color = NavStrPurpleLight.toArgb() })
        c.drawCircle(mid, 330f, 200f, fill.apply { color = WHITE })
        val icon = RoadBadge.icon(badge)
        if (icon != null) icon.drawOn(c, mid - 125f, 330f - 125f, 250f, NavStrPurple.toArgb())
        else text(c, context.getString(RoadBadge.name(badge)), 330f, 210f, NavStrPurple.toArgb(), bold = true, centered = true)
        text(c, context.getString(RoadBadge.name(badge)), 610f, 96f, WHITE, bold = true)
        text(c, context.getString(RoadBadge.mine(badge)), 740f, 46f, NavStrPurpleLight.toArgb())
        ContextCompat.getDrawable(context, R.drawable.ic_launcher_foreground)?.apply { setBounds(325, 850, 325 + 190, 850 + 190); draw(c) }
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = WHITE; textSize = 64f; typeface = Typeface.DEFAULT_BOLD }
        c.drawText(context.getString(R.string.app_name), 505f, 965f, p)
        return bmp
    }

    /** [s] centered across the picture, wrapped when it is long: its top at [y], or its middle. */
    private fun text(c: Canvas, s: String, y: Float, size: Float, ink: Int, bold: Boolean = false, centered: Boolean = false) {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = size; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
        val l = StaticLayout.Builder.obtain(s, 0, s.length, p, SIZE - 160).setAlignment(Layout.Alignment.ALIGN_CENTER).build()
        c.save()
        c.translate(80f, if (centered) y - l.height / 2f else y)
        l.draw(c)
        c.restore()
    }
}
