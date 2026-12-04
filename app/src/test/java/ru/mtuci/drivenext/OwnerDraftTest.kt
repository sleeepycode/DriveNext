package ru.mtuci.drivenext
import org.junit.Assert.*
import org.junit.Test
import ru.mtuci.drivenext.domain.model.OwnerDraft
class OwnerDraftTest {
    private val valid = OwnerDraft(address="Москва, ул. Авиамоторная, 8",year="2020",brand="Лада",model="Веста",transmission="MT",mileage="12000",description="Автомобиль в хорошем состоянии")
    @Test fun validCyrillicDetails() = assertTrue(valid.detailsValid(2026))
    @Test fun addressRequired() = assertFalse(valid.copy(address=" ").addressValid())
    @Test fun transmissionRequired() = assertFalse(valid.copy(transmission="").detailsValid(2026))
    @Test fun yearNotFuture() = assertFalse(valid.copy(year="2027").detailsValid(2026))
    @Test fun mileageNonNegative() = assertFalse(valid.copy(mileage="-1").detailsValid(2026))
    @Test fun positivePrice() = assertFalse(valid.copy(dailyPrice="0").detailsValid(2026))
    @Test fun descriptionRequired() = assertFalse(valid.copy(description="").detailsValid(2026))
    @Test fun photoLimit() = assertEquals(5,valid.addPhotos((1..7).map { "content://$it" }).photos.size)
    @Test fun duplicatePhotosIgnored() = assertEquals(1,valid.addPhotos(listOf("content://1","content://1")).photos.size)
    @Test fun photoRequired() = assertFalse(valid.photosValid())
    @Test fun removePhoto() = assertTrue(valid.addPhotos(listOf("a","b")).removePhoto("a").photos == listOf("b"))
    @Test fun fivePhotosValid() = assertTrue(valid.addPhotos((1..5).map { "content://$it" }).photosValid())
}
