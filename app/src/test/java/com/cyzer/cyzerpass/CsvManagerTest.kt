package com.cyzer.cyzerpass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvCodecTest {

    @Test
    fun roundTripsQuotesCommasAndNewlines() {
        val rows = listOf(
            listOf("name", "notes"),
            listOf("A, B", "line1\nline2 \"quoted\"")
        )
        val encoded = Csv.encode(rows)
        assertEquals(rows, Csv.parse(encoded))
    }

    @Test
    fun parsesBomCrLfAndTrailingBlankLines() {
        val text = "\uFEFFname,url,username,password\r\nExample,https://example.com,me,secret\r\n\r\n"
        val rows = Csv.parse(text)
        assertEquals(2, rows.size)
        assertEquals(listOf("Example", "https://example.com", "me", "secret"), rows[1])
    }

    @Test
    fun preservesEmptyFields() {
        val rows = Csv.parse("a,b,c\n1,,3\n")
        assertEquals(listOf("1", "", "3"), rows[1])
    }
}

class CsvManagerTest {

    @Test
    fun parsesChromeExport() {
        val csv = """
            name,url,username,password,note
            GitHub,https://github.com/login,octo@example.com,hunter2-long,"Work, personal"
            Example,,me,pass,
        """.trimIndent()
        val preview = CsvManager.parseImport(csv, now = 1000L)
        assertEquals(2, preview.total)
        assertEquals(0, preview.skippedRows)
        val github = preview.entries[0]
        assertEquals("GitHub", github.title)
        assertEquals(listOf("github.com"), github.websites)
        assertEquals("octo@example.com", github.username)
        assertEquals("hunter2-long", github.password)
        assertEquals("Work, personal", github.notes)
        assertEquals(VaultCategories.LOGINS, github.category)
        assertEquals(1000L, github.id)
        assertEquals(1001L, preview.entries[1].id)
    }

    @Test
    fun parsesBitwardenExportAndSkipsNotes() {
        val csv = "folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp\n" +
            "Work,0,login,GitHub,,,0,https://github.com,me,secret,$rfcSecret\n" +
            "Work,0,note,Recovery codes,1234,,,,,\n" +
            "Personal,0,login,App,,,0,androidapp://com.example.app,me,pass,\n"
        val preview = CsvManager.parseImport(csv, now = 10L)
        assertEquals(2, preview.total)
        assertEquals(1, preview.skippedRows)
        val github = preview.entries[0]
        assertEquals("Work", github.customLabel)
        assertEquals(rfcSecret, github.totpSecret)
        assertTrue(Totp.isValid(github.totpSecret))
        assertEquals(listOf("com.example.app"), preview.entries[1].websites)
    }

    @Test
    fun dropsInvalidTotpInsteadOfStoringGarbage() {
        val csv = "name,url,username,password,totp\nX,example.com,u,p,bad 0189 secret\n"
        val entry = CsvManager.parseImport(csv, now = 1L).entries.single()
        assertEquals("", entry.totpSecret)
    }

    @Test
    fun flagsDuplicatesAgainstExistingVault() {
        val existing = listOf(
            PasswordEntry(id = 1L, title = "GitHub", username = "me", password = "p", websites = listOf("github.com"))
        )
        val csv = "name,url,username,password\nGitHub,https://github.com/login,me,new-password\nGitLab,gitlab.com,me,other\n"
        val preview = CsvManager.parseImport(csv, existing = existing, now = 100L)
        assertEquals(2, preview.total)
        assertEquals(setOf(0), preview.duplicateIndices)
        assertEquals(listOf(1), preview.uniqueIndices)
    }

    @Test
    fun exportImportRoundTripKeepsCardsTotpAndNotes() {
        val original = listOf(
            PasswordEntry(
                id = 1L,
                title = "GitHub",
                username = "me",
                password = "s3cret!",
                websites = listOf("github.com", "github.io"),
                notes = "line1\nline2",
                totpSecret = rfcSecret,
                customLabel = "Work"
            ),
            PasswordEntry(
                id = 2L,
                title = "Visa",
                category = VaultCategories.CARDS,
                cardHolder = "ME",
                cardNumber = "4111 1111 1111 1111",
                cardExpiry = "12/30",
                cardCvv = "123"
            )
        )
        val exported = CsvManager.export(original)
        assertTrue(exported.startsWith(CsvManager.EXPORT_HEADER))
        val parsed = CsvManager.parseImport(exported, now = 500L).entries
        assertEquals(2, parsed.size)
        assertEquals("line1\nline2", parsed[0].notes)
        assertEquals(rfcSecret, parsed[0].totpSecret)
        assertEquals("Work", parsed[0].customLabel)
        assertEquals(listOf("github.com", "github.io"), parsed[0].websites)
        assertEquals(VaultCategories.CARDS, parsed[1].category)
        assertEquals("4111111111111111", parsed[1].cardNumber)
        assertEquals("12/30", parsed[1].cardExpiry)
        assertEquals("123", parsed[1].cardCvv)
        assertTrue(parsed[0].isLogin)
        assertTrue(parsed[1].isCard)
    }

    @Test
    fun exportImportRoundTripKeepsIdentityWebsitesAndCustomFields() {
        val original = listOf(
            PasswordEntry(
                id = 1L,
                title = "Me",
                category = VaultCategories.IDENTITIES,
                fullName = "Ada Lovelace",
                email = "ada@example.com",
                phone = "+55 11 90000-0000",
                company = "Analytical Engines",
                addressLine1 = "Rua A, 1",
                addressLine2 = "Sala 2",
                city = "São Paulo",
                state = "SP",
                postalCode = "01000-000",
                country = "Brasil",
                customFields = listOf(
                    CustomField("Passport", "AB123456", isSecret = true),
                    CustomField("Loyalty", "999")
                )
            )
        )
        val exported = CsvManager.export(original)
        val parsed = CsvManager.parseImport(exported, now = 500L).entries.single()
        assertEquals(VaultCategories.IDENTITIES, parsed.category)
        assertTrue(parsed.isIdentity)
        assertEquals("Ada Lovelace", parsed.fullName)
        assertEquals("ada@example.com", parsed.email)
        assertEquals("+55 11 90000-0000", parsed.phone)
        assertEquals("Analytical Engines", parsed.company)
        assertEquals("Rua A, 1", parsed.addressLine1)
        assertEquals("Sala 2", parsed.addressLine2)
        assertEquals("São Paulo", parsed.city)
        assertEquals("SP", parsed.state)
        assertEquals("01000-000", parsed.postalCode)
        assertEquals("Brasil", parsed.country)
        assertEquals(listOf(CustomField("Passport", "AB123456", isSecret = true), CustomField("Loyalty", "999", isSecret = false)), parsed.customFields)
        assertTrue(parsed.passwordHistory.isEmpty())
    }

    @Test
    fun importRecognizesBitwardenIdentitiesAndDropsPasswordHistory() {
        val csv = "type,name,identity_full_name,identity_email,identity_phone,identity_company,identity_address1,identity_city,identity_country,login_uri\n" +
            "identity,Ada,Ada Lovelace,ada@example.com,+55,Engines,Rua A,São Paulo,Brasil,https://example.com\n"
        val entry = CsvManager.parseImport(csv, now = 1L).entries.single()
        assertEquals(VaultCategories.IDENTITIES, entry.category)
        assertEquals("Ada Lovelace", entry.fullName)
        assertEquals("ada@example.com", entry.email)
        assertEquals("", entry.password)
    }

    @Test
    fun rejectsFilesWithNoRecognisedColumns() {
        val preview = CsvManager.parseImport("foo,bar\n1,2\n", now = 1L)
        assertEquals(0, preview.total)
    }

    @Test
    fun cardRowsWithoutCardsAreSkipped() {
        val preview = CsvManager.parseImport("type,name,username,password,notes\ncard,Empty,,,\nlogin,Site,user,pass\n", now = 1L)
        assertEquals(1, preview.total)
        assertEquals("Site", preview.entries.single().title)
    }

    @Test
    fun duplicateCheckIsCaseInsensitiveOnSiteAndUsername() {
        val existing = PasswordEntry(id = 1L, title = "GitHub", username = "Me", password = "p", websites = listOf("github.com"))
        val candidate = PasswordEntry(id = 2L, title = "github", username = "me", password = "q", websites = listOf("GITHUB.COM"))
        assertTrue(CsvManager.isDuplicate(existing, candidate))
        assertTrue(CsvManager.isDuplicate(existing, candidate.copy(isFavorite = true)))
    }

    private companion object {
        const val rfcSecret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
    }
}
