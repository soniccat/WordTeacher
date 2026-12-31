package com.aglushkov.wordteacher.android_app.features.book

import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Xml
import com.aglushkov.wordteacher.shared.model.BookAsset
import com.caverock.androidsvg.SVG
import okio.FileSystem
import okio.buffer
import org.xmlpull.v1.XmlPullParser
import kotlin.math.roundToInt

internal object BookSvg {
    init { SVG.setInternalEntitiesEnabled(false) }

    fun decode(asset: BookAsset, maxSize: Int): Bitmap? {
        if (asset.byteCount !in 1..1_048_576) return null
        val bytes = FileSystem.SYSTEM.source(asset.path).buffer().use {
            if (it.request(1_048_577L)) return null
            it.readByteArray()
        }
        if (!canRender(bytes)) return null
        val svg = bytes.inputStream().use(SVG::getFromInputStream)
        val width = svg.documentWidth.takeIf { it.isFinite() && it > 0 }
            ?: svg.documentViewBox?.width()?.takeIf { it.isFinite() && it > 0 } ?: 1f
        val height = svg.documentHeight.takeIf { it.isFinite() && it > 0 }
            ?: svg.documentViewBox?.height()?.takeIf { it.isFinite() && it > 0 } ?: 1f
        if (svg.documentViewBox == null) svg.setDocumentViewBox(0f, 0f, width, height)
        svg.setDocumentWidth("100%")
        svg.setDocumentHeight("100%")
        val largest = maxOf(width, height)
        val raster = Bitmap.createBitmap((width / largest * maxSize).roundToInt().coerceIn(1, maxSize),
            (height / largest * maxSize).roundToInt().coerceIn(1, maxSize), Bitmap.Config.ARGB_8888)
        svg.renderToCanvas(Canvas(raster))
        return raster
    }

    private fun canRender(bytes: ByteArray): Boolean {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        val shapeIds = mutableSetOf<String>()
        val uses = mutableListOf<String>()
        var nodeCount = 0
        bytes.inputStream().use { input ->
            parser.setInput(input, null)
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.DOCDECL -> if (parser.text.orEmpty().contains('[')) return false
                    XmlPullParser.START_TAG -> {
                        if (parser.depth > 48 || ++nodeCount > 4000 || parser.attributeCount > 96) return false
                        when (parser.name.substringAfter(':')) {
                            "image", "foreignObject", "script" -> return false
                            "use" -> {
                                val href = (0 until parser.attributeCount).firstNotNullOfOrNull {
                                    if (parser.getAttributeName(it).substringAfter(':') == "href") parser.getAttributeValue(it) else null
                                }
                                if (href?.startsWith('#') != true || uses.size >= 128) return false
                                uses.add(href.drop(1))
                            }
                            in SHAPES -> parser.getAttributeValue(null, "id")?.let(shapeIds::add)
                        }
                    }
                }
                parser.nextToken()
            }
        }
        return uses.all { it in shapeIds }
    }

    private val SHAPES = setOf("path", "rect", "circle", "ellipse", "line", "polygon", "polyline")
}
