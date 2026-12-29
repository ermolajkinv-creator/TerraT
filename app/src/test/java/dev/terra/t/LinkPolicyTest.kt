package dev.terra.t

import org.junit.Assert.*
import org.junit.Test

class LinkPolicyTest {
    @Test fun shareParametersAndFragment() {
        val link = "https://www.tiktok.com/@a/video/1?%75tm_source=t&_t=42&foo=%2f&bar=x+y#clip"
        assertEquals("https://www.tiktok.com/@a/video/1?foo=%2f&bar=x+y#clip", LinkPolicy.clean(link))
        assertEquals("https://vm.tiktok.com/abc/", LinkPolicy.clean("https://vm.tiktok.com/abc/?_r=1"))
    }
    @Test fun untrustedAndUnrelatedValuesPassThrough() {
        for (s in listOf("private message https://tiktok.com/x?_t=x", "https://nottiktok.com/?_t=1",
            "https://tiktok.com.example.org/?_t=42", "https://u@tiktok.com/?timestamp=1", "https://tiktok.com/#foo?_t=x"))
            assertEquals(s, LinkPolicy.clean(s))
    }
    @Test fun onlyHttpsMediaFromExpectedHosts() {
        assertTrue(LinkPolicy.media("https://v1.tiktokcdn.com/path"))
        for (s in listOf("file:///tmp/file", "http://www.tiktok.com", "https://evil.tiktokcdn.com.attacker.test",
                "https://localhost/a", "https://someone@tiktokcdn.com/", "https://www.tiktok.com:8000/X"))
            assertFalse(LinkPolicy.media(s))
    }
}
