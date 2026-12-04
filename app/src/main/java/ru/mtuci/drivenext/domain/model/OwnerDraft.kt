package ru.mtuci.drivenext.domain.model

import java.time.Year
import java.util.UUID

data class OwnerDraft(
    val requestId: String = UUID.randomUUID().toString(),
    val address: String = "", val year: String = "", val brand: String = "", val model: String = "",
    val transmission: String = "", val mileage: String = "", val description: String = "",
    val dailyPrice: String = "2500", val fuel: String = "Бензин", val photos: List<String> = emptyList()
) {
    fun addressValid() = address.isNotBlank() && address.trim().length <= 300
    fun detailsValid(currentYear: Int = Year.now().value) = addressValid() &&
        year.toIntOrNull()?.let { it in 1886..currentYear } == true &&
        brand.isNotBlank() && brand.trim().length <= 80 && model.isNotBlank() && model.trim().length <= 80 &&
        transmission in listOf("AT", "MT", "CVT", "AMT") &&
        mileage.toIntOrNull()?.let { it in 0..5_000_000 } == true && description.isNotBlank() && description.trim().length <= 2000 &&
        dailyPrice.toIntOrNull()?.let { it in 1..1_000_000 } == true && fuel in listOf("Бензин", "Дизель", "Гибрид", "Электро")
    fun addPhotos(values: List<String>) = copy(photos = (photos + values.filter { it.isNotBlank() }).distinct().take(5))
    fun removePhoto(uri: String) = copy(photos = photos - uri)
    fun photosValid() = photos.size in 1..5 && photos.distinct().size == photos.size
}
