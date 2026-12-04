package ru.mtuci.drivenext.domain.repository
import ru.mtuci.drivenext.domain.model.OwnerDraft
interface OwnerRepository {
    suspend fun saveDraft(draft: OwnerDraft)
    suspend fun publish(draft: OwnerDraft)
}
