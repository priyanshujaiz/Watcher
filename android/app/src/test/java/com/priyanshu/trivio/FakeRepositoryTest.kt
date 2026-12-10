package com.priyanshu.trivio

import com.priyanshu.trivio.data.model.Category
import com.priyanshu.trivio.data.repository.FakeInterviewRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class FakeRepositoryTest {
    @Test
    fun personasMatchBackendIds() = runBlocking {
        val ids = FakeInterviewRepository().personas().first().map { it.id }.toSet()
        assertEquals(setOf("senior", "hr", "intern"), ids)
    }

    @Test
    fun everyCategoryMapsToABackendKey() {
        Category.entries.forEach { assertNotNull(Category.fromApi(it.apiKey)) }
    }
}
