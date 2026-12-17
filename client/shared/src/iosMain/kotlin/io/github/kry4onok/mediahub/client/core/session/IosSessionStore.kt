@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.kry4onok.mediahub.client.core.session

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

class IosSessionStore(
    private val service: String = "io.github.kry4onok.mediahub.client.session",
) : SessionStore {
    private val dispatcher = Dispatchers.IO.limitedParallelism(1)

    override suspend fun read(origin: String): String? =
        withContext(dispatcher) {
            withQuery(origin) { query ->
                CFDictionarySetValue(query, kSecReturnData, kCFBooleanTrue)
                CFDictionarySetValue(query, kSecMatchLimit, kSecMatchLimitOne)
                memScoped {
                    val result = alloc<CFTypeRefVar>()
                    val status = SecItemCopyMatching(query, result.ptr)
                    if (status == errSecItemNotFound) return@memScoped null
                    requireSuccess(status)
                    val data = result.value as CFDataRef
                    try {
                        val size = CFDataGetLength(data).toInt()
                        if (size == 0) null else CFDataGetBytePtr(data)!!.reinterpret<ByteVar>().readBytes(size).decodeToString()
                    } finally {
                        CFRelease(data)
                    }
                }
            }
        }

    override suspend fun write(
        origin: String,
        token: String,
    ): Unit =
        withContext(dispatcher) {
            require(token.isNotBlank())
            val bytes = token.encodeToByteArray()
            val data =
                bytes.usePinned {
                    requireNotNull(CFDataCreate(kCFAllocatorDefault, it.addressOf(0).reinterpret(), bytes.size.toLong()))
                }
            try {
                withQuery(origin) { query ->
                    val attributes = dictionary()
                    try {
                        CFDictionarySetValue(attributes, kSecValueData, data)
                        CFDictionarySetValue(attributes, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
                        val status = SecItemUpdate(query, attributes)
                        if (status == errSecItemNotFound) {
                            CFDictionarySetValue(query, kSecValueData, data)
                            CFDictionarySetValue(query, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
                            requireSuccess(SecItemAdd(query, null))
                        } else {
                            requireSuccess(status)
                        }
                    } finally {
                        CFRelease(attributes)
                    }
                }
            } finally {
                CFRelease(data)
            }
        }

    override suspend fun clear(origin: String): Unit =
        withContext(dispatcher) {
            withQuery(origin) { query ->
                val status = SecItemDelete(query)
                if (status != errSecItemNotFound) requireSuccess(status)
            }
        }

    private fun <T> withQuery(
        origin: String,
        block: (CFMutableDictionaryRef) -> T,
    ): T {
        val query = dictionary()
        val serviceValue = requireNotNull(CFStringCreateWithCString(kCFAllocatorDefault, service, kCFStringEncodingUTF8))
        val accountValue = requireNotNull(CFStringCreateWithCString(kCFAllocatorDefault, origin, kCFStringEncodingUTF8))
        try {
            CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
            CFDictionarySetValue(query, kSecAttrService, serviceValue)
            CFDictionarySetValue(query, kSecAttrAccount, accountValue)
            return block(query)
        } finally {
            CFRelease(query)
            CFRelease(serviceValue)
            CFRelease(accountValue)
        }
    }

    private fun dictionary(): CFMutableDictionaryRef =
        requireNotNull(
            CFDictionaryCreateMutable(kCFAllocatorDefault, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr),
        )

    private fun requireSuccess(status: Int) {
        check(status == errSecSuccess) { "Не удалось получить доступ к защищённому хранилищу сессии (Keychain status $status)" }
    }
}
