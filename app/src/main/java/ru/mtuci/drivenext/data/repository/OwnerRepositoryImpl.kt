package ru.mtuci.drivenext.data.repository
import android.content.Context
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import ru.mtuci.drivenext.data.remote.OwnerRemote
import ru.mtuci.drivenext.domain.model.OwnerDraft
import ru.mtuci.drivenext.domain.repository.OwnerRepository
class OwnerRepositoryImpl(private val client: SupabaseClient, context: Context) : OwnerRepository {
    private val remote = OwnerRemote(context.applicationContext)
    private fun token() = requireNotNull(client.auth.currentSessionOrNull()).accessToken
    override suspend fun saveDraft(draft: OwnerDraft) = remote.save(draft, token())
    override suspend fun publish(draft: OwnerDraft) = remote.publish(draft, requireNotNull(client.auth.currentUserOrNull()).id, token())
}
