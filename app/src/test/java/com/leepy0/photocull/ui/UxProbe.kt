package com.leepy0.photocull.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckPreset
import com.google.android.apps.common.testing.accessibility.framework.Parameters
import com.google.android.apps.common.testing.accessibility.framework.ViewChecker
import com.google.android.apps.common.testing.accessibility.framework.utils.contrast.BitmapImage
import java.io.File
import java.util.Locale
import kotlin.math.pow
import org.json.JSONArray
import org.json.JSONObject
import org.robolectric.shadows.ShadowBuild

/** UX 채점용 임시 측정기. main에 병합하지 않는다. */
object UxProbe {
    private val out = File("build/ux-probe.jsonl")

    private fun emit(o: JSONObject) = synchronized(this) { out.appendText(o.toString() + "\n") }

    private fun ancestors(n: SemanticsNode) = generateSequence(n) { it.parent }

    private fun rect(r: Rect, d: Float) = JSONArray(listOf(r.left / d, r.top / d, r.right / d, r.bottom / d).map { Math.round(it * 10) / 10.0 })

    private fun lum(c: Int): Double {
        fun ch(v: Int): Double { val x = v / 255.0; return if (x <= 0.03928) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * ch(c shr 16 and 255) + 0.7152 * ch(c shr 8 and 255) + 0.0722 * ch(c and 255)
    }

    private fun contrast(a: Int, b: Int): Double {
        val x = lum(a); val y = lum(b)
        return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }

    /** 배경 = 영역에서 가장 흔한 색, 글자 = 충분히 자주 나오는 색 중 배경과 대비가 가장 큰 색 */
    private fun measure(bmp: Bitmap, r: Rect): JSONObject? {
        val l = r.left.toInt().coerceIn(0, bmp.width); val t = r.top.toInt().coerceIn(0, bmp.height)
        val w = r.right.toInt().coerceIn(0, bmp.width) - l; val h = r.bottom.toInt().coerceIn(0, bmp.height) - t
        if (w < 6 || h < 6) return null
        val px = IntArray(w * h); bmp.getPixels(px, 0, w, l, t, w, h)
        val hist = HashMap<Int, Int>()
        for (p in px) hist.merge(p, 1, Int::plus)
        val bg = hist.maxByOrNull { it.value } ?: return null
        val need = maxOf(6, px.size / 1000)
        val fg = hist.filter { it.value >= need }.maxByOrNull { contrast(it.key, bg.key) } ?: return null
        return JSONObject().put("c", Math.round(contrast(fg.key, bg.key) * 100) / 100.0)
            .put("bg", String.format("%06X", bg.key and 0xFFFFFF)).put("fg", String.format("%06X", fg.key and 0xFFFFFF))
            .put("bgShare", Math.round(100.0 * bg.value / px.size) / 100.0)
    }

    fun run(rule: ComposeContentTestRule, name: String, dark: Boolean) {
        val d = rule.density.density
        val root = rule.onRoot(useUnmergedTree = true).fetchSemanticsNode()
        val png = File("build/outputs/roborazzi/$name.png")
        val bmp = BitmapFactory.decodeFile(png.path)
        emit(JSONObject().put("k", "screen").put("s", name).put("dark", dark).put("w", root.size.width / d).put("h", root.size.height / d)
            .put("font", rule.density.fontScale).put("bmpW", bmp?.width ?: 0).put("pxW", root.size.width))
        fun walk(n: SemanticsNode) {
            val res = mutableListOf<TextLayoutResult>()
            n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(res)
            val lay = res.firstOrNull()
            val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
            if (lay != null && !text.isNullOrBlank()) {
                val b = n.boundsInRoot
                val str = lay.layoutInput.text.text
                val midWord = (0 until lay.lineCount - 1).count { i ->
                    val e = lay.getLineEnd(i)
                    e in 1 until str.length && str[e - 1].isLetterOrDigit() && str[e].isLetterOrDigit()
                }
                val style = lay.layoutInput.style
                emit(JSONObject().put("k", "text").put("s", name).put("t", text).put("b", rect(b, d))
                    .put("w", n.size.width / d).put("h", n.size.height / d)
                    .put("sp", if (style.fontSize.isSp) style.fontSize.value else 0f).put("wt", style.fontWeight?.weight ?: 400)
                    .put("lines", lay.lineCount).put("ell", (0 until lay.lineCount).any { lay.isLineEllipsized(it) })
                    .put("ovf", lay.hasVisualOverflow).put("exc", lay.multiParagraph.didExceedMaxLines).put("wov", (0 until lay.lineCount).maxOf { lay.getLineRight(it) } - n.size.width)
                    .put("hov", lay.multiParagraph.height - lay.size.height).put("lh", lay.multiParagraph.getLineHeight(0)).put("mid", midWord)
                    .put("clip", b.height < n.size.height - 2 || b.width < n.size.width - 2)
                    .put("scroll", ancestors(n).any { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) || it.config.contains(SemanticsProperties.HorizontalScrollAxisRange) })
                    .put("dis", ancestors(n).any { it.config.contains(SemanticsProperties.Disabled) })
                    .put("m", bmp?.let { measure(it, b) }))
            }
            n.children.forEach(::walk)
        }
        walk(root)
        rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().forEach { n ->
            val c = n.config
            emit(JSONObject().put("k", "tap").put("s", name).put("touch", rect(n.touchBoundsInRoot, d)).put("b", rect(n.boundsInRoot, d))
                .put("w", n.size.width / d).put("h", n.size.height / d)
                .put("t", c.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text })
                .put("desc", c.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" "))
                .put("role", c.getOrNull(SemanticsProperties.Role)?.toString())
                .put("state", c.getOrNull(SemanticsProperties.StateDescription))
                .put("dis", c.contains(SemanticsProperties.Disabled)))
        }
        atf(root, name, bmp)
    }

    /** Google Accessibility Test Framework(접근성 검사기 앱과 같은 엔진) */
    private fun atf(root: SemanticsNode, name: String, bmp: Bitmap?) {
        val old = android.os.Build.FINGERPRINT
        try {
            ShadowBuild.setFingerprint("roborazzi")
            val view = (root.root as ViewRootForTest).view
            val params = Parameters().apply { if (bmp != null) putScreenCapture(BitmapImage(bmp)) }
            val checks = AccessibilityCheckPreset.getAccessibilityHierarchyChecksForPreset(AccessibilityCheckPreset.LATEST)
            val results = ViewChecker().setObtainCharacterLocations(true).runChecksOnView(checks, view, params)
            emit(JSONObject().put("k", "atfRun").put("s", name).put("n", results.size)
                .put("types", JSONObject(results.groupingBy { "${it.sourceCheckClass.simpleName}:${it.type}" }.eachCount() as Map<*, *>)))
            results.filter { it.type.name in setOf("ERROR", "WARNING", "INFO") }.forEach { r ->
                val el = r.element
                emit(JSONObject().put("k", "atf").put("s", name).put("type", r.type.name).put("check", r.sourceCheckClass.simpleName)
                    .put("msg", r.getMessage(Locale.ENGLISH).toString()).put("t", el?.text?.toString()).put("desc", el?.contentDescription?.toString())
                    .put("b", el?.boundsInScreen?.toShortString()))
            }
        } catch (e: Throwable) {
            emit(JSONObject().put("k", "atfError").put("s", name).put("e", e.toString().take(300)))
        } finally {
            ShadowBuild.setFingerprint(old)
        }
    }
}
