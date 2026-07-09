package com.example.util

import java.security.MessageDigest
import java.util.UUID

object PinHasher {
    fun generateSalt(): String {
        return UUID.randomUUID().toString().take(8)
    }

    fun hash(pin: String, salt: String): String {
        val input = pin + salt
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

object LoginAttemptGuard {
    private val attempts = mutableMapOf<String, Int>()
    private val lockTime = mutableMapOf<String, Long>()
    
    fun getAttempts(username: String): Int = attempts[username.lowercase()] ?: 0
    
    fun recordFailedAttempt(username: String) {
        val u = username.lowercase()
        val count = (attempts[u] ?: 0) + 1
        attempts[u] = count
        if (count >= 5) {
            lockTime[u] = System.currentTimeMillis() + 60_000 // lock for 60 seconds
        }
    }
    
    fun isLocked(username: String): Boolean {
        val u = username.lowercase()
        val lockUntil = lockTime[u] ?: return false
        if (System.currentTimeMillis() > lockUntil) {
            // Unlock
            lockTime.remove(u)
            attempts[u] = 0
            return false
        }
        return true
    }
    
    fun getRemainingLockSeconds(username: String): Int {
        val u = username.lowercase()
        val lockUntil = lockTime[u] ?: return 0
        val remaining = lockUntil - System.currentTimeMillis()
        return (remaining / 1000).toInt().coerceAtLeast(0)
    }
    
    fun resetAttempts(username: String) {
        val u = username.lowercase()
        attempts.remove(u)
        lockTime.remove(u)
    }
}
