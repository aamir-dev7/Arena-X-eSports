package com.example.security

/**
 * Transaction validation helpers. Intentionally holds no secrets: every
 * security decision that needs a key is made by the backend engine.
 */
object SecurityProtectionEngine {

    fun validateTransactionAmount(amount: Double, maxAllowed: Double = 100000.0): Boolean {
        return amount.isFinite() && !amount.isNaN() && amount > 0.0 && amount <= maxAllowed
    }
}
