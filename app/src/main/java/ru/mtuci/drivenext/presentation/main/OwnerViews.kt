package ru.mtuci.drivenext.presentation.main

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.net.Uri
import androidx.core.widget.doAfterTextChanged
import ru.mtuci.drivenext.R
import ru.mtuci.drivenext.databinding.*
import ru.mtuci.drivenext.domain.model.OwnerDraft

internal class OwnerViews(inflater: LayoutInflater, parent: ViewGroup, private val vm: CatalogViewModel, screen: CatalogViewModel.Screen, gallery: () -> Unit, camera: () -> Unit) {
    private val context = parent.context
    private var address: FragmentOwnerAddressBinding? = null
    private var details: FragmentOwnerDetailsBinding? = null
    private var photos: FragmentOwnerPhotosBinding? = null
    private var shownPhotos: List<String>? = null
    private val transmissions = listOf("Выберите трансмиссию", "AT", "MT", "CVT", "AMT")
    private val fuels = listOf("Бензин", "Дизель", "Гибрид", "Электро")
    init {
        val d = vm.ui.value.ownerDraft
        when (screen) {
            CatalogViewModel.Screen.ADD_CAR -> FragmentOwnerIntroBinding.inflate(inflater,parent,true).also { b -> b.ownerBack.setOnClickListener { vm.back() }; b.ownerNext.setOnClickListener { vm.ownerStart() } }
            CatalogViewModel.Screen.OWNER_ADDRESS -> address = FragmentOwnerAddressBinding.inflate(inflater,parent,true).also { b ->
                b.ownerBack.setOnClickListener { vm.back() }; b.ownerNext.setOnClickListener { vm.ownerAddressNext() }
                field(b.ownerAddress,d.address) { copy(address = it) }
            }
            CatalogViewModel.Screen.OWNER_DETAILS -> details = FragmentOwnerDetailsBinding.inflate(inflater,parent,true).also { b ->
                b.ownerBack.setOnClickListener { vm.back() }; b.ownerNext.setOnClickListener { vm.ownerDetailsNext() }
                field(b.ownerYear,d.year) { copy(year = it) }; field(b.ownerBrand,d.brand) { copy(brand = it) }; field(b.ownerModel,d.model) { copy(model = it) }
                field(b.ownerMileage,d.mileage) { copy(mileage = it) }; field(b.ownerDescription,d.description) { copy(description = it) }; field(b.ownerPrice,d.dailyPrice) { copy(dailyPrice = it) }
                spinner(b.ownerTransmission,transmissions,transmissions.indexOf(d.transmission).coerceAtLeast(0)) { copy(transmission = if (it == transmissions[0]) "" else it) }
                spinner(b.ownerFuel,fuels,fuels.indexOf(d.fuel).coerceAtLeast(0)) { copy(fuel = it) }
            }
            CatalogViewModel.Screen.OWNER_PHOTOS -> photos = FragmentOwnerPhotosBinding.inflate(inflater,parent,true).also { b ->
                b.ownerBack.setOnClickListener { vm.back() }; b.ownerNext.setOnClickListener { vm.ownerPublish() }
                b.ownerGallery.setOnClickListener { gallery() }; b.ownerCamera.setOnClickListener { camera() }
            }
            CatalogViewModel.Screen.OWNER_SUCCESS -> FragmentOwnerSuccessBinding.inflate(inflater,parent,true).ownerNext.setOnClickListener { vm.home() }
            else -> Unit
        }
    }
    private fun field(view: EditText, initial: String, update: OwnerDraft.(String) -> OwnerDraft) {
        view.imeHintLocales = android.os.LocaleList.forLanguageTags("ru-RU,en-US")
        view.setText(initial)
        view.doAfterTextChanged { vm.editOwner { d -> d.update(it.toString()) } }
    }
    private fun spinner(view: Spinner, values: List<String>, selected: Int, update: OwnerDraft.(String) -> OwnerDraft) {
        view.adapter = ArrayAdapter(context,android.R.layout.simple_spinner_item,values).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        view.setSelection(selected)
        view.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, v: View?, position: Int, id: Long) { vm.editOwner { it.update(values[position]) } }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }
    fun render(ui: CatalogViewModel.Ui) {
        val d = ui.ownerDraft
        address?.let { it.ownerNext.isEnabled = d.addressValid() && !ui.busy; it.ownerNext.alpha = if (it.ownerNext.isEnabled) 1f else .45f; it.ownerAddress.isEnabled = !ui.busy }
        details?.let { b ->
            b.ownerNext.isEnabled = d.detailsValid() && !ui.busy; b.ownerNext.alpha = if (b.ownerNext.isEnabled) 1f else .45f
            listOf(b.ownerYear,b.ownerBrand,b.ownerModel,b.ownerMileage,b.ownerDescription,b.ownerPrice,b.ownerTransmission,b.ownerFuel).forEach { it.isEnabled = !ui.busy }
        }
        photos?.let { b ->
            b.ownerPhotoCount.text = "Добавлено: ${d.photos.size} / 5"
            b.ownerNext.isEnabled = d.photosValid() && !ui.busy; b.ownerNext.alpha = if (b.ownerNext.isEnabled) 1f else .45f
            b.ownerGallery.isEnabled = d.photos.size < 5 && !ui.busy; b.ownerCamera.isEnabled = b.ownerGallery.isEnabled
            if (shownPhotos != d.photos) {
                shownPhotos = d.photos; b.ownerPhotoList.removeAllViews()
                d.photos.chunked(2).forEach { group ->
                    val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                    group.forEach { uri ->
                        val cell = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                        val image = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; contentDescription = "Фото автомобиля" }
                        // Decode sampled thumbnails rather than loading original full-sized bitmaps.
                        runCatching { android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(context.contentResolver, Uri.parse(uri))) { decoder, info, _ -> decoder.setTargetSampleSize(maxOf(1,(maxOf(info.size.width,info.size.height)+499)/500)) } }.onSuccess { image.setImageBitmap(it) }
                        cell.addView(image, LinearLayout.LayoutParams(-1,(130*context.resources.displayMetrics.density).toInt()))
                        val remove = TextView(context).apply { text = "Удалить фото"; gravity = android.view.Gravity.CENTER; setPadding(0,12,0,12); setTextColor(context.getColor(R.color.primary)); setOnClickListener { vm.editOwner { it.removePhoto(uri) } } }
                        cell.addView(remove,LinearLayout.LayoutParams(-1,-2)); row.addView(cell,LinearLayout.LayoutParams(0,-2,1f).apply { setMargins(3,3,3,3) })
                    }; b.ownerPhotoList.addView(row)
                }
            }
            for (i in 0 until b.ownerPhotoList.childCount) { val row = b.ownerPhotoList.getChildAt(i) as LinearLayout; for(j in 0 until row.childCount) (row.getChildAt(j) as LinearLayout).getChildAt(1).isEnabled = !ui.busy }
        }
    }
}
