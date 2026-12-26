package su.nnedition.kord.cli

/** Читает --key=value, --key value и отдельные флаги, используя последнее вхождение. */
internal fun parseCommandLineProperties(args: Array<out String?>?): Map<String, String> {
    if (args.isNullOrEmpty()) return emptyMap()
    return buildMap {
        var index = 0
        while (index < args.size) {
            val arg = args[index++] ?: continue
            if (!arg.startsWith("--")) continue

            val option = arg.removePrefix("--")
            val separator = option.indexOf('=')
            val next = args.getOrNull(index)
            when {
                separator > 0 -> put(option.substring(0, separator).trim(), option.substring(separator + 1).trim())
                next != null && !next.startsWith("--") -> {
                    put(option.trim(), next.trim())
                    index++
                }
                else -> put(option.trim(), "true")
            }
        }
    }
}
