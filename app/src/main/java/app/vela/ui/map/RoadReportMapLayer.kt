package app.vela.ui.map

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import app.vela.core.data.RoadReport
import app.vela.service.NavGlyphs
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

/**
 * Drivers' road reports on the map during a drive (NavSTR): a purple pin with the picture of what
 * was reported ([app.vela.ui.RoadReport.icon]), its tip on the spot. It draws the reports the drive
 * has already loaded for its route, so nothing is asked of a relay for it. An empty list takes the
 * layer off the map.
 */
internal object RoadReportMapLayer {
    private const val SRC = "vela-roadreports-src"
    private const val LAYER = MapLayerOrder.ROAD_REPORTS
    private const val ICON_PROP = "icon"
    private const val PIN_W_DP = 48f
    private const val TIP_DP = 9f

    fun apply(style: Style, reports: List<RoadReport>) {
        if (reports.isEmpty()) {
            style.removeLayer(LAYER)
            style.removeSource(SRC)
            return
        }
        val features = FeatureCollection.fromFeatures(
            reports.map { r ->
                val img = "vela-roadreport-${r.type.name.lowercase()}"
                if (style.getImage(img) == null) style.addImage(img, pin(app.vela.ui.RoadReport.icon(r.type)))
                Feature.fromGeometry(Point.fromLngLat(r.at.lng, r.at.lat)).apply { addStringProperty(ICON_PROP, img) }
            },
        )
        style.getSourceAs<GeoJsonSource>(SRC)?.let { it.setGeoJson(features); return }
        style.addSource(GeoJsonSource(SRC, features))
        val layer = SymbolLayer(LAYER, SRC).withProperties(
            PropertyFactory.iconImage(Expression.get(ICON_PROP)),
            PropertyFactory.iconSize(
                Expression.interpolate(
                    Expression.linear(), Expression.zoom(),
                    Expression.stop(10f, 0.65f), Expression.stop(14f, 0.8f), Expression.stop(17f, 1f),
                ),
            ),
            PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
            // Always drawn, and labels place around it.
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(false),
        )
        style.place(layer, MapLayerOrder.roadReports(StyleStack(style)))
    }

    /** The pin: a purple disc with a white rim and a tip at the bottom, [icon] in white on it. */
    private fun pin(icon: ImageVector): Bitmap {
        val dm = Resources.getSystem().displayMetrics
        val d = dm.density
        val w = PIN_W_DP * d
        val h = w + TIP_DP * d
        val bmp = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
        bmp.density = dm.densityDpi // MapLibre scales an image by its bitmap density
        val c = Canvas(bmp)
        val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
        val purple = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = NavGlyphs.PURPLE }
        val r = w / 2
        val rim = 2.5f * d
        fun shape(inset: Float) = Path().apply {
            addCircle(r, r, r - inset, Path.Direction.CW)
            val half = r * 0.45f - inset / 2
            // The same way round as the disc, or the two would cut a hole where they overlap.
            moveTo(r + half, w - r * 0.2f - inset)
            lineTo(r, h - inset * 1.6f)
            lineTo(r - half, w - r * 0.2f - inset)
            close()
        }
        c.drawPath(shape(0f), white)
        c.drawPath(shape(rim), purple)
        val side = w * 0.58f
        c.translate((w - side) / 2, (w - side) / 2)
        c.scale(side / icon.viewportWidth, side / icon.viewportHeight)
        draw(c, icon.root)
        return bmp
    }

    /** Draws a vector's paths in white: Compose has no way to paint an [ImageVector] on a plain
     *  canvas. The app's own icons move a group and never turn or scale one. */
    private fun draw(c: Canvas, group: VectorGroup) {
        c.save()
        c.translate(group.translationX, group.translationY)
        for (node in group) when (node) {
            is VectorGroup -> draw(c, node)
            is VectorPath -> {
                val path = node.pathData.toPath().asAndroidPath()
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
                if (node.fill != null) c.drawPath(path, paint)
                if (node.stroke != null) {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = node.strokeLineWidth
                    paint.strokeCap = Paint.Cap.ROUND
                    paint.strokeJoin = Paint.Join.ROUND
                    c.drawPath(path, paint)
                }
            }
        }
        c.restore()
    }
}
