package com.yugahashimoto.andcode.feature.chat

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.unit.em

private val symbols =
    mapOf(
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ",
        "epsilon" to "ϵ", "theta" to "θ", "lambda" to "λ", "mu" to "μ",
        "pi" to "π", "rho" to "ρ", "sigma" to "σ", "tau" to "τ",
        "phi" to "ϕ", "omega" to "ω", "Delta" to "Δ", "Sigma" to "Σ",
        "cdots" to "⋯", "ldots" to "…", "cdot" to "·", "times" to "×",
        "infty" to "∞", "leq" to "≤", "geq" to "≥", "neq" to "≠",
        "approx" to "≈", "to" to "→", "pm" to "±",
    )

private val command = Regex("""\\([a-zA-Z]+)""")
private val script = Regex("""([_^])(?:\{([^{}_^]+)\}|(\\[a-zA-Z]+|[a-zA-Z0-9]))""")

// Only render the subset we can represent faithfully with styled text.
internal fun renderDisplayMath(source: String): AnnotatedString? {
    val result = AnnotatedString.Builder()
    var index = 0
    while (index < source.length) {
        val char = source[index]
        when {
            char == '_' || char == '^' -> {
                if (result.length == 0) return null
                val match = script.matchAt(source, index) ?: return null
                val argument = match.groupValues[2].ifEmpty { match.groupValues[3] }
                val shift = if (char == '_') BaselineShift.Subscript else BaselineShift.Superscript
                result.pushStyle(SpanStyle(baselineShift = shift, fontSize = 0.75.em))
                result.append(mathSymbols(argument) ?: return null)
                result.pop()
                index = match.range.last + 1
            }
            else -> {
                val end = source.indexOfAny(charArrayOf('_', '^'), index).let { if (it < 0) source.length else it }
                result.append(mathSymbols(source.substring(index, end)) ?: return null)
                index = end
            }
        }
    }
    return result.toAnnotatedString().takeIf { it.isNotBlank() }
}

private fun mathSymbols(text: String): String? {
    val converted = command.replace(text) { symbols[it.groupValues[1]] ?: it.value }
    if (converted.any { it in "\\{}$%&#~" }) return null
    return converted.replace(Regex("\\s+"), " ").replace('-', '−')
}
