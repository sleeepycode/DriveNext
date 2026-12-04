package ru.mtuci.drivenext.domain.usecase
import ru.mtuci.drivenext.domain.model.OwnerDraft
import ru.mtuci.drivenext.domain.repository.OwnerRepository
class OwnerUseCases(private val repository: OwnerRepository) {
    suspend fun save(draft: OwnerDraft) { require(draft.detailsValid()); repository.saveDraft(draft) }
    suspend fun publish(draft: OwnerDraft) { require(draft.detailsValid() && draft.photosValid()); repository.publish(draft) }
}
