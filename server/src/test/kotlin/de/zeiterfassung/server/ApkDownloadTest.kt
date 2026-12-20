package de.zeiterfassung.server

import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import java.io.File
import java.nio.file.Files
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class ApkDownloadTest {
    private fun newApp(dir: File) = App(Config(dir, 0, ZoneId.of("Europe/Berlin"), 3, 3, null, null, "auto", false))

    @Test
    fun `ohne APK meldet health nichts und der Download gibt 404`() = testApplication {
        val app = newApp(Files.createTempDirectory("ze-apk").toFile())
        application { module(app) }
        assertContains(client.get("/api/v1/health").bodyAsText(), "\"apkAvailable\":false")
        assertEquals(HttpStatusCode.NotFound, client.get("/download/zeiterfassung.apk").status)
    }

    @Test
    fun `APK im Datenordner wird ohne Anmeldung ausgeliefert`() = testApplication {
        val dir = Files.createTempDirectory("ze-apk").toFile()
        File(dir, "zeiterfassung.apk").writeBytes(byteArrayOf(0x50, 0x4B, 3, 4))
        val app = newApp(dir)
        application { module(app) }
        assertContains(client.get("/api/v1/health").bodyAsText(), "\"apkAvailable\":true")
        val r = client.get("/download/zeiterfassung.apk")
        assertEquals(HttpStatusCode.OK, r.status)
        assertEquals(4, r.body<ByteArray>().size)
        assertContains(r.headers["Content-Disposition"].orEmpty(), "zeiterfassung.apk")
    }
}
