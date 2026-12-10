package app.cardlock

/** In-memory, short-lived permissions. Gone if the app restarts, which only ever makes things stricter. */
object Passes {
    private val pkgs = HashSet<String>()

    /** Until this time, the Settings/uninstall guard stays out of the way (set after a correct code). */
    @Volatile var adminUntil = 0L

    @Synchronized fun grant(pkg: String) { pkgs.add(pkg) }
    @Synchronized fun has(pkg: String) = pkg in pkgs
    @Synchronized fun clearExcept(pkg: String) { pkgs.retainAll(setOf(pkg)) }
    @Synchronized fun clear() { pkgs.clear() }
}
