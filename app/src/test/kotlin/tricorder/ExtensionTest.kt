package tricorder

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ExtensionTest {
    @get:Rule val tmp = TemporaryFolder()
    private val pair = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
    private fun sum(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private fun pack(files: Map<String, String> = mapOf("index.html" to "hi", "js/a.js" to "1"), api: Int = 1, said: Map<String, String> = files, id: String = "a-test"): ByteArray {
        val j = JSONObject().put("id", id).put("version", "1.0.0").put("api", api).put("title", JSONObject().put("en", "A")).put("text", JSONObject().put("en", "B")).put("files", JSONObject(said.mapValues { sum(it.value.toByteArray()) })).toString().toByteArray()
        val s = Signature.getInstance("SHA256withECDSA").run { initSign(pair.private); update(j); sign() }
        return ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> fun put(n: String, b: ByteArray) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() }; put("extension.json", j); put("signature", Base64.getEncoder().encode(s)); files.forEach { (n, t) -> put(n, t.toByteArray()) } } }.toByteArray() }
    private fun refused(b: ByteArray, key: java.security.PublicKey = pair.public): String { val to = java.io.File(tmp.root, "x"); val e = assertThrows(NotTaken::class.java) { unpack(b.inputStream(), to, key) }; assertFalse("nothing is written", to.exists()); return e.why }

    @Test fun `a signed one is unpacked`() { val to = tmp.newFolder(); val x = unpack(pack().inputStream(), to, pair.public); assertEquals("a-test", x.id); assertEquals("A", x.title); assertEquals("1", java.io.File(to, "js/a.js").readText()) }
    @Test fun `others are refused`() {
        assertEquals("THE SIGNATURE IS WRONG", refused(pack(), publisher()))
        assertEquals("THE SIGNATURE IS WRONG", refused(pack(said = mapOf("index.html" to "other", "js/a.js" to "1"))))
        assertEquals("THE SIGNATURE IS WRONG", refused(pack(said = mapOf("index.html" to "hi"))))
        assertEquals("IT NEEDS A NEWER VERSION OF THE APP", refused(pack(api = 99)))
        for (n in listOf("../a", "/a", "a/../b", ".x", "a//b")) assertEquals(n, "THIS IS NOT AN EXTENSION", refused(pack(mapOf(n to "x"))))
        assertEquals("THIS IS NOT AN EXTENSION", refused("no zip".toByteArray())); assertThrows(IllegalArgumentException::class.java) { unpack(pack(id = "../up").inputStream(), java.io.File(tmp.root, "y"), pair.public) } }
    @Test fun `answers of the importer`() { assertEquals("A SHIP CAN ONLY BE READ FROM ITS LINK", imports("f", JSONObject("""{"error":"ship"}""")).single().error); assertNotNull(imports("f", JSONObject("""{"list":[{"code":"nonsense"}]}""")).single().error.takeIf { it.isNotEmpty() }) }
    @Test fun `the packed extension is right`() { val f = java.io.File("../dist").listFiles().orEmpty().filter { it.name.startsWith("sta-import-") }.maxByOrNull { it.lastModified() } ?: return; assertEquals("sta-import", unpack(f.inputStream(), tmp.newFolder()).id) }
}
