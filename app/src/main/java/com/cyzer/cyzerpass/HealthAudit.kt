package com.cyzer.cyzerpass

/** Purely local vault health checks. No network, no breach API, no telemetry. */
enum class HealthIssue { WEAK, COMMON, REUSED, MISSING_2FA }

data class HealthFinding(
    val entry: PasswordEntry,
    val issues: List<HealthIssue>
)

data class HealthReport(
    val findings: List<HealthFinding>,
    val weakCount: Int,
    val commonCount: Int,
    val reusedCount: Int,
    val missing2faCount: Int,
    val totalLogins: Int
) {
    val totalIssues: Int
        get() = findings.sumOf { it.issues.size }

    val isClean: Boolean
        get() = findings.isEmpty()
}

object HealthAudit {
    /**
     * Small bundled blocklist of the most common passwords people still keep. Kept
     * deliberately tiny (no multi-MB wordlist) and matched case-insensitively.
     */
    private val COMMON_PASSWORDS: Set<String> = setOf(
        "123456", "password", "12345678", "qwerty", "123456789", "12345",
        "1234", "111111", "1234567", "dragon", "123123", "baseball",
        "abc123", "football", "monkey", "letmein", "696969", "shadow",
        "master", "666666", "qwertyuiop", "123321", "mustang", "1234567890",
        "michael", "654321", "pussy", "superman", "1qaz2wsx", "7777777",
        "fuckyou", "121212", "000000", "qazwsx", "123qwe", "killer",
        "trustno1", "jordan", "jennifer", "zxcvbnm", "asdfgh", "hunter",
        "buster", "soccer", "harley", "batman", "andrew", "tigger",
        "sunshine", "iloveyou", "fuckme", "2000", "charlie", "robert",
        "thomas", "hockey", "ranger", "daniel", "starwars", "klaster",
        "112233", "george", "asshole", "computer", "michelle", "jessica",
        "pepper", "1111", "zxcvbn", "555555", "11111111", "131313",
        "freedom", "777777", "pass", "fuck", "maggie", "159753",
        "aaaaaa", "ginger", "princess", "joshua", "cheese", "amanda",
        "summer", "love", "ashley", "nicole", "chelsea", "biteme",
        "matthew", "access", "yankees", "987654321", "dallas", "austin",
        "thunder", "taylor", "matrix", "welcome", "admin", "senha",
        "senha123", "mudar123", "123mudar", "brasil", "flamengo",
        "corinthians", "palmeiras", "santos", "saopaulo", "gremio",
        "internacional", "cruzeiro", "atletico", "bahia", "fortaleza",
        "password1", "password123", "qwerty123", "admin123", "root",
        "toor", "changeme", "secret", "default", "guest", "login",
        "abc12345", "passw0rd", "p@ssw0rd", "p@ssword", "qwerty1",
        "asdf1234", "zaq12wsx", "1q2w3e4r", "1q2w3e4r5t", "q1w2e3r4"
    )

    fun analyze(entries: List<PasswordEntry>): HealthReport {
        val logins = entries.filter { it.isLogin && it.password.isNotEmpty() }

        // Count identical non-empty passwords across logins (case-sensitive, as stored).
        val passwordCounts = HashMap<String, Int>()
        for (entry in logins) {
            passwordCounts[entry.password] = (passwordCounts[entry.password] ?: 0) + 1
        }

        var weak = 0
        var common = 0
        var reused = 0
        var missing2fa = 0
        val findings = ArrayList<HealthFinding>()

        for (entry in logins) {
            val issues = ArrayList<HealthIssue>(4)
            val lower = entry.password.lowercase()
            val isCommon = lower in COMMON_PASSWORDS
            // Common passwords are a subset of weak; report them once under COMMON.
            if (isCommon) {
                issues += HealthIssue.COMMON
                common++
            } else if (PasswordStrengthMeter.evaluate(entry.password) == PasswordStrength.WEAK) {
                issues += HealthIssue.WEAK
                weak++
            }
            val isReused = (passwordCounts[entry.password] ?: 0) > 1
            if (isReused) {
                issues += HealthIssue.REUSED
                reused++
            }
            if (entry.totpSecret.isBlank()) {
                issues += HealthIssue.MISSING_2FA
                missing2fa++
            }
            if (issues.isNotEmpty()) {
                findings += HealthFinding(entry, issues)
            }
        }

        // Most severe first: common, weak, reused, then missing 2FA; stable by title.
        val severity = mapOf(
            HealthIssue.COMMON to 0,
            HealthIssue.WEAK to 1,
            HealthIssue.REUSED to 2,
            HealthIssue.MISSING_2FA to 3
        )
        findings.sortWith(
            compareBy<HealthFinding> { f -> f.issues.minOfOrNull { severity[it] ?: 9 } ?: 9 }
                .thenBy { it.entry.title.lowercase() }
        )

        return HealthReport(
            findings = findings,
            weakCount = weak,
            commonCount = common,
            reusedCount = reused,
            missing2faCount = missing2fa,
            totalLogins = logins.size
        )
    }

    /** Exposed for tests and the UI copy. */
    fun commonPasswordCount(): Int = COMMON_PASSWORDS.size
}
