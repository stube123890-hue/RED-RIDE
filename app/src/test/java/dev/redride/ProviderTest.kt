package dev.redride

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ProviderTest {
    private val reply="""{"choices":[{"message":{"content":" Answer "},"finish_reason":"stop"}]}"""
    @Test fun addressesStayBoundToTheirProvider() {
        assertEquals("https://api.deepseek.com/chat/completions",Endpoints.url(Provider.DEEPSEEK,"https://example.org/"))
        assertEquals("https://example.org/v1/chat/completions",Endpoints.url(Provider.CUSTOM,"https://example.org/v1/"))
        assertEquals("https://example.org/v1/chat/completions",Endpoints.url(Provider.CUSTOM,"https://example.org/v1/chat/completions"))
        for(url in listOf("http://example.org","https://other@example.org","https://example.org/a/../b",
              "https://example.org/../x","https://example.org/abc?foo=bar","https://example.org/#x","https://example.org:65536"))
            assertThrows(RideError::class.java) { Endpoints.url(Provider.CUSTOM,url) }
        for(url in listOf("http://10.0.0.1:8080","http://127.0.0.1","http://localhost:8080","http://127.0.0.1:0"))
            assertThrows(RideError::class.java) { Endpoints.url(Provider.LOCAL,url) }
    }
    @Test fun apiMessagesKeepKeyOutOfBody() {
        for(p in Provider.entries.filter { it.keyed }) {
            val ep=Endpoints.url(p,"https://example.org/v1")
            val profile=Profile(p,ep,p.example.ifEmpty { "sample" },"unit-test-only")
            val body=ChatApi.payload(profile,"system text","task",128)
            val data=JSONObject(body)
            assertFalse(body.contains(profile.key))
            assertFalse(profile.toString().contains(profile.key))
            assertEquals(128,data.getInt("max_tokens"))
            assertEquals("task",data.getJSONArray("messages").getJSONObject(1).getString("content"))
            assertEquals(p==Provider.DEEPSEEK,data.has("thinking"))
            assertEquals(p==Provider.GEMINI,data.has("reasoning_effort"))
            for(key in listOf("","x\ny","x y")) assertThrows(RideError::class.java){ Profile(p,ep,"model",key) }
        }
        assertThrows(RideError::class.java){ Profile(Provider.LOCAL,Endpoints.url(Provider.LOCAL,Provider.LOCAL.base),"model","wrong") }
        assertThrows(RideError::class.java){ Profile(Provider.DEVICE,"https://example.org","","") }
    }
    @Test fun answerParsingChecksTruncation() {
        assertEquals("Answer",ChatApi.readAnswer(reply))
        for(body in listOf("invalid","{}","""{"choices":[]}""",reply.replace("stop","length"),
                reply.replace("Answer",""),reply.replace("\" Answer \"","null")))
            assertThrows(RideError::class.java){ ChatApi.readAnswer(body) }
    }
    @Test fun loopbackSendsPostAndRejectsRedirectAndQuota() {
        val server=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        val ok=AtomicBoolean()
        try {
            server.createContext("/") { ex ->
                val path=ex.requestURI.path
                val code=when(path){
                    "/v1/chat/completions" -> 200
                    "/r/chat/completions" -> 302
                    else -> 429
                }
                val body=ex.requestBody.bufferedReader().use { it.readText() }
                if(code==200) ok.set(ex.requestMethod=="POST" && ex.requestHeaders.getFirst("Authorization")==null &&
                    JSONObject(body).getString("model")=="instruct")
                if(code==302) ex.responseHeaders.add("Location","/v1/chat/completions")
                val out=reply.toByteArray()
                ex.sendResponseHeaders(code,out.size.toLong())
                ex.responseBody.use { it.write(out) }
            }
            server.start()
            fun call(path:String):String {
                val ep=Endpoints.url(Provider.LOCAL,"http://127.0.0.1:${server.address.port}/$path")
                return ChatApi.complete(Profile(Provider.LOCAL,ep,"instruct",""),"header","test",64,Ticket())
            }
            assertEquals("Answer",call("v1"))
            assertTrue(ok.get())
            assertTrue(assertThrows(RideError::class.java) { call("r") }.message!!.contains("Redirect"))
            assertTrue(assertThrows(RideError::class.java) { call("q") }.message!!.contains("429"))
        } finally { server.stop(0) }
    }
    @Test fun cancellationIsTerminal() {
        val latch=CountDownLatch(1)
        val t=Ticket()
        t.attach { latch.countDown() }
        t.cancel()
        t.cancel()
        assertTrue(latch.await(5,TimeUnit.SECONDS))
        assertThrows(CancellationException::class.java){ t.checkOpen() }
        assertThrows(CancellationException::class.java){ t.attach {} }
    }
    private fun fakeFile()="LITERTLM".toByteArray()+ByteArray(1_048_576)
    @Test fun replacesModelOnlyAfterDigestMatches() {
        val dir=Files.createTempDirectory("model").toFile()
        try {
            val target=dir.resolve("assistant.litertlm")
            target.writeText("previous")
            val bytes=fakeFile()
            val hash=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
            ModelFile.write(bytes.inputStream(),target,bytes.size.toLong(),hash,Ticket()){_,_->}
            assertArrayEquals(bytes,target.readBytes())
            assertFalse(dir.resolve("model.partial").exists())
        } finally { dir.deleteRecursively() }
    }
    @Test fun failedInstallsKeepPreviousModelAndRemovePartialFile() {
        val dir=Files.createTempDirectory("model").toFile()
        try {
            val target=dir.resolve("assistant.litertlm")
            target.writeText("previous")
            val good=fakeFile()
            fun install(data:ByteArray,length:Long=-1,hash:String?=null,ticket:Ticket=Ticket()) {
                ModelFile.write(data.inputStream(),target,length,hash,ticket){_,_->}
            }
            assertThrows(RideError::class.java){ install(ByteArray(256)) }
            assertThrows(RideError::class.java){ install(good.copyOf(90)) }
            assertThrows(RideError::class.java){ install(good,good.size.toLong()+1) }
            assertThrows(RideError::class.java){ install(good,hash="bad") }
            assertThrows(CancellationException::class.java){ install(good,ticket=Ticket().apply {cancel()}) }
            assertEquals("previous",target.readText())
            assertFalse(dir.resolve("model.partial").exists())
        } finally { dir.deleteRecursively() }
    }
}
