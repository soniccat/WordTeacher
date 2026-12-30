package com.aglushkov.wordteacher.shared.general

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString

@Composable
fun HtmlString.toAnnotatedString(
    linkColor: Color,
    onLinkClicked: ((url: String) -> Unit)? = null,
): AnnotatedString {
    return buildAnnotatedString {
        append(text)

        for (link in links) {
            addClickableText(HTML_STRING_TAG_LINK, link.start, link.end, SpanStyle(color = linkColor)) {
                onLinkClicked?.invoke(link.href)
            }
        }
    }
}

fun AnnotatedString.Builder.addClickableText(
    tag: String,
    start: Int,
    end: Int,
    style: SpanStyle,
    onClick: () -> Unit,
) {
    addLink(LinkAnnotation.Clickable(tag, TextLinkStyles(style = style)) { onClick() }, start, end)
}

const val HTML_STRING_TAG_LINK = "link"
