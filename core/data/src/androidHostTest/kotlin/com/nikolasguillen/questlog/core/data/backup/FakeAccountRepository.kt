package com.nikolasguillen.questlog.core.data.backup

import com.nikolasguillen.questlog.core.domain.repository.AccountRepository
import com.nikolasguillen.questlog.core.model.Account
import com.nikolasguillen.questlog.core.model.AppResult
import com.nikolasguillen.questlog.core.model.AuthProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** An [AccountRepository] whose signed-in account is [account]; only [observeAccount] is implemented. */
class FakeAccountRepository(initial: Account? = null) : AccountRepository {
    val account = MutableStateFlow(initial)

    override val signInProvider: AuthProvider get() = throw NotImplementedError()
    override fun observeAccount(): Flow<Account?> = account
    override suspend fun signIn(onAccountPicked: () -> Unit): AppResult<Account> = throw NotImplementedError()
    override suspend fun signOut(): AppResult<Unit> = throw NotImplementedError()
    override suspend fun reauthenticate(onAccountPicked: () -> Unit): AppResult<Unit> = throw NotImplementedError()
    override suspend fun deleteAccount(): AppResult<Unit> = throw NotImplementedError()
}
