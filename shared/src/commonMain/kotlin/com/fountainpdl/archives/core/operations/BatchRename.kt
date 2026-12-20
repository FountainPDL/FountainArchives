package com.fountainpdl.archives.core.operations

import com.fountainpdl.archives.core.storage.FileItem

enum class CaseMode(val label: String) {
    KEEP("Keep"),
    LOWER("lowercase"),
    UPPER("UPPERCASE"),
    TITLE("Title Case"),
}

/**
 * How to build new names. Steps run in this order on the name without its extension:
 * template, find and replace, letter case, prefix and suffix. In [template], `{name}` is the
 * old name and `{n}` the counter.
 */
data class RenameRules(
    val template: String = "",
    val find: String = "",
    val replace: String = "",
    val caseMode: CaseMode = CaseMode.KEEP,
    val prefix: String = "",
    val suffix: String = "",
    val start: Int = 1,
    val step: Int = 1,
    /** Minimum digits for {n}; 3 gives 001. */
    val padding: Int = 1,
    /** When false the extension is part of the name the rules work on. */
    val keepExtension: Boolean = true,
)

/** One planned rename. [problem] is set when it cannot be done; unchanged names are not problems. */
data class RenamePlan(val item: FileItem, val newName: String, val problem: String?) {
    val changes: Boolean get() = newName != item.name
    val ok: Boolean get() = problem == null
}

object BatchRename {
    fun plan(items: List<FileItem>, rules: RenameRules, siblingNames: Set<String> = emptySet()): List<RenamePlan> {
        val built = items.mapIndexed { index, item ->
            val (stem, extension) = split(item, rules.keepExtension)
            var name = if (rules.template.isNotBlank()) {
                rules.template
                    .replace("{name}", stem)
                    .replace("{n}", number(rules.start.toLong() + rules.step.toLong() * index, rules.padding))
            } else {
                stem
            }
            if (rules.find.isNotEmpty()) name = name.replace(rules.find, rules.replace)
            name = when (rules.caseMode) {
                CaseMode.KEEP -> name
                CaseMode.LOWER -> name.lowercase()
                CaseMode.UPPER -> name.uppercase()
                CaseMode.TITLE -> titleCase(name)
            }
            name = rules.prefix + name + rules.suffix
            item to (name + extension)
        }
        // Names that stay in the folder untouched, and what each new name would clash with.
        val renamed = items.map { it.name.lowercase() }.toSet()
        val others = siblingNames.map { it.lowercase() }.filter { it !in renamed }.toSet()
        val counts = built.groupingBy { it.second.lowercase() }.eachCount()
        return built.map { (item, newName) ->
            val problem = when {
                newName == item.name -> null
                NameRules.problem(newName) != null -> NameRules.problem(newName)
                (counts[newName.lowercase()] ?: 0) > 1 -> "Another item would get the same name"
                newName.lowercase() in others -> "A different item in this folder already has this name"
                else -> null
            }
            RenamePlan(item, newName, problem)
        }
    }

    /** How to apply a plan without clashes. See [order]. */
    class Order(val viaTemporary: List<RenamePlan>, val direct: List<RenamePlan>)

    /**
     * Renames that take another renamed item's current name (swaps, shifts) must first move aside.
     * Apply [Order.viaTemporary] to temporary names, then [Order.direct] to their final names,
     * then move the temporary ones to their final names.
     */
    fun order(plans: List<RenamePlan>): Order {
        val changing = plans.filter { it.changes && it.ok }
        val current = changing.map { it.item.name.lowercase() }.toSet()
        val (blocked, direct) = changing.partition { it.newName.lowercase() in current && it.newName.lowercase() != it.item.name.lowercase() }
        return Order(blocked, direct)
    }

    private fun split(item: FileItem, keepExtension: Boolean): Pair<String, String> {
        if (!keepExtension || item.isDirectory) return item.name to ""
        val dot = item.name.lastIndexOf('.')
        return if (dot <= 0 || dot == item.name.lastIndex) item.name to "" else item.name.substring(0, dot) to item.name.substring(dot)
    }

    private fun number(value: Long, padding: Int): String {
        val digits = value.toString()
        val width = padding.coerceIn(1, 12)
        return if (value < 0 || digits.length >= width) digits else "0".repeat(width - digits.length) + digits
    }

    private fun titleCase(text: String): String {
        val out = StringBuilder(text.length)
        var startOfWord = true
        for (c in text) {
            out.append(if (startOfWord && c.isLetter()) c.uppercaseChar() else if (c.isLetter()) c.lowercaseChar() else c)
            startOfWord = !c.isLetterOrDigit() && c != '\''
        }
        return out.toString()
    }
}
