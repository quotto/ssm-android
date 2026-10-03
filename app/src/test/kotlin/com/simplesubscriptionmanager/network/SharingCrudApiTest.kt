package com.simplesubscriptionmanager.network

import com.simplesubscriptionmanager.data.SharingOperationEntity
import com.simplesubscriptionmanager.data.SharingOperationType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SharingCrudApiTest {
    @Test fun `category update sends exact persisted request and headers`() = runBlocking {
        val transport = CrudTransport(ApiHttpResponse(200, "application/json", "{\"itemRevision\":8,\"workspaceRevision\":9}"))
        val api = SharingCrudApiClient(SharingApiClient("https://example.test", IdTokenProvider { "token" }, transport))
        val operation = operation(SharingOperationType.CRUD_CATEGORY_UPDATE, "{\"expectedRevision\":7,\"name\":\"Food\",\"color\":\"#EF5350\"}")
        api.mutate(operation)
        assertEquals("PATCH", transport.method)
        assertEquals("https://example.test/v1/sharing/categories/${operation.target_item_id}", transport.url)
        assertEquals(operation.request_body, transport.body)
        assertEquals(operation.item_mutation_id, transport.headers["X-Mutation-Id"])
        assertEquals(operation.workspace_id, transport.headers["X-Workspace-Id"])
    }

    @Test fun `malformed mutation response is rejected`() = runBlocking {
        val api = SharingCrudApiClient(SharingApiClient("https://example.test", IdTokenProvider { "token" }, CrudTransport(ApiHttpResponse(200, "application/json", "{}"))))
        val error = runCatching { api.mutate(operation(SharingOperationType.CRUD_SUBSCRIPTION_UPDATE, "{}")) }.exceptionOrNull() as SharingApiException
        assertEquals(SharingApiFailureKind.INVALID_RESPONSE, error.kind)
    }

    @Test fun `item conflict parses current category without exposing raw body`() = runBlocking {
        val body = """{"error":{"code":"ITEM_CONFLICT","message":"conflict","requestId":"r","currentItem":{"id":"00000000-0000-4000-8000-000000000030","name":"Latest","color":"#EF5350","revision":8,"createdAt":1,"updatedAt":2}}}"""
        val api = SharingCrudApiClient(SharingApiClient("https://example.test", IdTokenProvider { "token" }, CrudTransport(ApiHttpResponse(409, "application/json", body, "ITEM_CONFLICT"))))
        val operation = operation(SharingOperationType.CRUD_CATEGORY_UPDATE, "{}")
        val error = runCatching { api.mutate(operation) }.exceptionOrNull() as SharingApiException
        val current = api.conflictItem(operation, error) as SharingConflictItem.Category
        assertEquals("Latest", current.value.name)
        assertFalse(error.message!!.contains("Latest"))
    }

    @Test fun `item conflict with null current item is a valid deleted item response`() = runBlocking {
        val body = """{"error":{"code":"ITEM_CONFLICT","message":"conflict","requestId":"r","currentItem":null}}"""
        val api = SharingCrudApiClient(SharingApiClient("https://example.test", IdTokenProvider { "token" }, CrudTransport(ApiHttpResponse(409, "application/json", body, "ITEM_CONFLICT"))))
        val operation = operation(SharingOperationType.CRUD_CATEGORY_UPDATE, "{}")
        val error = runCatching { api.mutate(operation) }.exceptionOrNull() as SharingApiException

        assertNull(api.conflictItem(operation, error))
    }
}

private class CrudTransport(private val response: ApiHttpResponse) : ApiTransport {
    var method: String? = null; var url: String? = null; var headers = emptyMap<String, String>(); var body: String? = null
    override suspend fun get(url: String, bearerToken: String) = response
    override suspend fun request(method: String, url: String, bearerToken: String, headers: Map<String, String>, body: String?, maxBodyBytes: Int): ApiHttpResponse {
        this.method = method; this.url = url; this.headers = headers; this.body = body; return response
    }
}

private fun operation(type: SharingOperationType, body: String) = SharingOperationEntity(operation_type = type.name,
    workspace_id = "00000000-0000-4000-8000-000000000010", target_item_id = "00000000-0000-4000-8000-000000000030",
    item_mutation_id = "00000000-0000-4000-8000-000000000020", expected_item_revision = 7, request_body = body, created_at = 1)
