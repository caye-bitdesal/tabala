package com.bitdesal.tabala.di

import kotlin.test.Test
import kotlin.test.assertEquals

class ApiConfigTest {

    @Test
    fun `normalizeServerOrigin strips trailing api v1 segment`() {
        assertEquals(
            "http://localhost:8080",
            ApiConfig("http://localhost:8080/api/v1").serverOrigin,
        )
        assertEquals(
            "https://api.muixerangadelx.com",
            ApiConfig("https://api.muixerangadelx.com/api/v1/").serverOrigin,
        )
    }

    @Test
    fun `normalizeServerOrigin preserves bare origin without trailing slash`() {
        assertEquals(
            "http://localhost:8080",
            ApiConfig("http://localhost:8080/").serverOrigin,
        )
        assertEquals(
            "https://api.muixerangadelx.com",
            ApiConfig("https://api.muixerangadelx.com").serverOrigin,
        )
    }
}
