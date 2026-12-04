package ru.mtuci.drivenext.presentation.main

import android.app.AlertDialog
import android.content.Intent
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import ru.mtuci.drivenext.core.settings.AppSettings
import ru.mtuci.drivenext.core.settings.BookingReminders
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.content.Context
import android.widget.ImageView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.SearchView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.coroutines.launch
import ru.mtuci.drivenext.R
import ru.mtuci.drivenext.databinding.FragmentHomeBinding
import ru.mtuci.drivenext.databinding.FragmentCatalogBinding
import ru.mtuci.drivenext.databinding.FragmentSettingsBinding
import ru.mtuci.drivenext.databinding.FragmentProfileBinding
import androidx.core.content.FileProvider
import android.net.Uri
import java.io.File

class HomeFragment : Fragment(R.layout.fragment_home) {
    private var binding: FragmentHomeBinding? = null
    private lateinit var vm: CatalogViewModel
    private var shown: CatalogViewModel.Screen? = null
    private var catalog: FragmentCatalogBinding? = null
    private var settings: FragmentSettingsBinding? = null
    private var profile: FragmentProfileBinding? = null
    private var ownerViews: OwnerViews? = null
    private var rentalViews: RentalViews? = null
    private var adapter: CarAdapter? = null
    private var updatingSearch = false
    private var updatingNav = false
    private var dialog: AlertDialog? = null
    private var renderedAvatar: ByteArray? = null
    private var displayedError: String? = null
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (isAdded) { AppSettings.setNotifications(requireContext(), allowed); if (allowed && ::vm.isInitialized) vm.refreshReminders() }
    }
    private val gallery = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && ::vm.isInitialized) vm.updateAvatar(uri.toString())
    }
    private val ownerSingleGallery = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && ::vm.isInitialized) vm.ownerPhotos(listOf(uri.toString()))
    }
    private val ownerGalleries = (2..5).associateWith { limit ->
        registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(limit)) { uris ->
            if (::vm.isInitialized) vm.ownerPhotos(uris.map { it.toString() })
        }
    }
    private fun pickOwnerPhotos() {
        val remaining = 5 - vm.ui.value.ownerDraft.photos.size
        val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        if (remaining == 1) ownerSingleGallery.launch(request) else ownerGalleries[remaining]?.launch(request)
    }
    private val ownerCamera = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (::vm.isInitialized) {
            val uri = vm.ui.value.pendingOwnerPhoto
            vm.pendingOwnerPhoto(null)
            if (success && uri != null) {
                vm.ownerPhotos(listOf(uri))
                if (vm.ui.value.ownerDraft.photos.size < 5 && isAdded && view != null && vm.ui.value.screen == CatalogViewModel.Screen.OWNER_PHOTOS)
                    AlertDialog.Builder(requireContext()).setMessage("Сделать ещё фотографию?").setNegativeButton("Готово", null).setPositiveButton("Да") { _, _ -> takeOwnerPhoto() }.show()
            }
        }
    }
    private fun takeOwnerPhoto() {
        if (vm.ui.value.ownerDraft.photos.size >= 5 || vm.ui.value.busy) return
        try {
            val folder = File(requireContext().cacheDir, "owner_photos").apply { mkdirs() }
            val file = File.createTempFile("car_", ".jpg", folder)
            val uri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.fileprovider", file)
            vm.pendingOwnerPhoto(uri.toString()); ownerCamera.launch(uri)
        } catch (_: Exception) { vm.pendingOwnerPhoto(null); AlertDialog.Builder(requireContext()).setMessage("Камера недоступна. Выберите фото из галереи.").setPositiveButton("ОК",null).show() }
    }
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentHomeBinding.bind(view)
        binding = b
        vm = ViewModelProvider(requireActivity(), CatalogViewModel.Factory(requireContext()))[CatalogViewModel::class.java]
        b.bottomNavigation.setOnItemSelectedListener {
            if (!updatingNav) when (it.itemId) {
                R.id.lab3_home -> { hideKeyboard(); catalog?.carSearch?.clearFocus(); vm.home() }
                R.id.lab3_saved -> vm.saved()
                R.id.lab3_settings -> vm.settings()
            }
            true
        }
        b.retryCatalog.setOnClickListener { vm.retry() }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!vm.back()) { isEnabled = false; requireActivity().onBackPressedDispatcher.onBackPressed(); isEnabled = true }
            }
        })
        vm.open()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                vm.ui.collect { render(it) }
            }
        }
    }
    private fun render(ui: CatalogViewModel.Ui) {
        val b = binding ?: return
        if (ui.signedOut) return
        val screen = ui.screen
        val previous = shown
        val list = screen == CatalogViewModel.Screen.HOME || screen == CatalogViewModel.Screen.SEARCH
        val previousList = previous == CatalogViewModel.Screen.HOME || previous == CatalogViewModel.Screen.SEARCH
        if (previous != screen && !(list && previousList)) {
            rentalViews?.close(); rentalViews = null
            b.catalogContent.removeAllViews()
            catalog = null; settings = null; profile = null; ownerViews = null; adapter = null; renderedAvatar = null
            when (screen) {
                CatalogViewModel.Screen.HOME, CatalogViewModel.Screen.SEARCH -> buildCatalog(b)
                CatalogViewModel.Screen.SETTINGS -> buildSettings(b)
                CatalogViewModel.Screen.PROFILE -> buildProfile(b)
                CatalogViewModel.Screen.ADD_CAR, CatalogViewModel.Screen.OWNER_ADDRESS, CatalogViewModel.Screen.OWNER_DETAILS, CatalogViewModel.Screen.OWNER_PHOTOS, CatalogViewModel.Screen.OWNER_SUCCESS -> ownerViews = OwnerViews(layoutInflater,b.catalogContent,vm,screen,{ pickOwnerPhotos() },{ takeOwnerPhoto() })
                else -> rentalViews = RentalViews(layoutInflater, b.catalogContent, vm, screen)
            }
        }
        shown = screen
        updatingNav = true
        val tab = when (screen) {
            CatalogViewModel.Screen.SETTINGS, CatalogViewModel.Screen.PROFILE, CatalogViewModel.Screen.BOOKINGS, CatalogViewModel.Screen.BOOKING_DETAILS, CatalogViewModel.Screen.ADD_CAR, CatalogViewModel.Screen.OWNER_ADDRESS, CatalogViewModel.Screen.OWNER_DETAILS, CatalogViewModel.Screen.OWNER_PHOTOS, CatalogViewModel.Screen.OWNER_SUCCESS -> R.id.lab3_settings
            CatalogViewModel.Screen.SAVED -> R.id.lab3_saved
            else -> R.id.lab3_home
        }
        if (b.bottomNavigation.selectedItemId != tab) b.bottomNavigation.selectedItemId = tab
        updatingNav = false
        b.bottomNavigation.isVisible = screen !in listOf(CatalogViewModel.Screen.RENT, CatalogViewModel.Screen.SUCCESS, CatalogViewModel.Screen.BOOKINGS, CatalogViewModel.Screen.BOOKING_DETAILS, CatalogViewModel.Screen.ADD_CAR, CatalogViewModel.Screen.OWNER_ADDRESS, CatalogViewModel.Screen.OWNER_DETAILS, CatalogViewModel.Screen.OWNER_PHOTOS, CatalogViewModel.Screen.OWNER_SUCCESS)
        b.bottomNavigation.menu.setGroupEnabled(0, !ui.busy || list)
        b.catalogProgress.isVisible = ui.busy
        b.catalogError.isVisible = ui.error != null
        b.errorText.text = ui.error.orEmpty()
        catalog?.let { c ->
            val searching = screen == CatalogViewModel.Screen.SEARCH
            c.searchTitle.isVisible = searching
            c.homeTitle.isVisible = !searching
            c.searchBack.isVisible = searching
            // Keep the actual input (including trailing spaces) during typing.
            if (previous == null || !previousList || (!c.carSearch.hasFocus() && c.carSearch.query.toString() != ui.query)) {
                updatingSearch = true
                c.carSearch.setQuery(ui.query, false)
                updatingSearch = false
            }
            adapter?.submitList(ui.cars)
            c.emptyCars.isVisible = !ui.busy && ui.error == null && ui.cars.isEmpty()
            c.emptyCars.text = if (searching) "По вашему запросу ничего не найдено" else "Нет доступных автомобилей"
        }
        settings?.let { s ->
            s.settingsName.text = ui.profile?.displayName.orEmpty()
            s.settingsEmail.text = ui.profile?.email.orEmpty()
            s.settingsProfile.isEnabled = ui.profile != null && !ui.busy
            showAvatar(s.settingsAvatar, ui.avatar)
        }
        profile?.let { p ->
            val user = ui.profile
            p.profileName.text = user?.displayName.orEmpty()
            p.profileSince.text = user?.createdAt?.take(10)?.let { "Присоединился: $it" }.orEmpty()
            p.profileEmail.text = user?.email.orEmpty()
            p.profileGender.text = when (user?.gender) { "male" -> "Мужской"; "female" -> "Женский"; else -> "Не указан" }
            p.profileGoogle.text = if (user?.provider == "google") user.email else "Не подключён"
            p.profileAvatar.isEnabled = user != null && !ui.busy
            p.profileChangePhoto.isEnabled = p.profileAvatar.isEnabled
            p.profileChangePhoto.text = if (user?.avatarPath.isNullOrBlank()) "Добавить фото" else if (!ui.busy && ui.avatar == null) "Фото недоступно · заменить" else "Изменить фото"
            p.profileLogout.isEnabled = !ui.busy
            showAvatar(p.profileAvatar, ui.avatar)
        }
        rentalViews?.render(ui)
        ownerViews?.render(ui)
        if (ui.error == null) displayedError = null
        if (ui.error != null && ui.error != displayedError && dialog?.isShowing != true) {
            displayedError = ui.error
            dialog = AlertDialog.Builder(requireContext()).setMessage(ui.error).setPositiveButton("ОК", null).create().also { it.show() }
        }
        if (ui.message != null && dialog?.isShowing != true) {
            dialog = AlertDialog.Builder(requireContext()).setMessage(ui.message).setPositiveButton("ОК", null)
                .setOnDismissListener { vm.dismissMessage() }.create().also { it.show() }
        }
    }
    private fun buildCatalog(b: FragmentHomeBinding) {
        val c = FragmentCatalogBinding.inflate(layoutInflater, b.catalogContent, true)
        catalog = c
        adapter = CarAdapter({ hideKeyboard(); vm.car(it, false) }, { hideKeyboard(); vm.car(it, true) })
        c.carList.layoutManager = LinearLayoutManager(requireContext())
        c.carList.adapter = adapter
        c.carSearch.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean { hideKeyboard(); vm.search(query.orEmpty(), true); return true }
            override fun onQueryTextChange(newText: String?): Boolean { if (!updatingSearch) vm.search(newText.orEmpty()); return true }
        })
        c.searchBack.setOnClickListener { hideKeyboard(); c.carSearch.clearFocus(); vm.home() }
        updatingSearch = true
        c.carSearch.setQuery(vm.ui.value.query, false)
        updatingSearch = false
        c.carSearch.clearFocus()
    }
    private fun buildSettings(b: FragmentHomeBinding) {
        hideKeyboard()
        val s = FragmentSettingsBinding.inflate(layoutInflater, b.catalogContent, true)
        settings = s
        s.settingsProfile.setOnClickListener { vm.profile() }
        s.settingsBookings.setOnClickListener { vm.bookings() }
        s.settingsAddCar.setOnClickListener { vm.addCar() }
        s.settingsTheme.setOnClickListener { themeDialog() }
        s.settingsNotifications.setOnClickListener { notificationDialog() }
        s.settingsHelp.setOnClickListener { AlertDialog.Builder(requireContext()).setTitle("Помощь").setMessage("Как арендовать автомобиль?\nОткройте каталог, выберите автомобиль и укажите даты аренды.\n\nКак отменить бронь?\nНастройки → Мои бронирования → Детали → Отменить.\n\nКак добавить автомобиль?\nНастройки → Подключить свой автомобиль. Заполните характеристики и загрузите фотографии.\n\nКак изменить фото профиля?\nОткройте профиль и нажмите на аватар или «Добавить фото».").setPositiveButton("Закрыть",null).show() }
        s.settingsInvite.setOnClickListener {
            val intent = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT,"Попробуй DriveNext — учебное приложение для аренды автомобилей. Спроси меня, как получить приложение!") }
            startActivity(Intent.createChooser(intent,"Пригласить друга"))
        }
    }
    private fun themeDialog() {
        val modes = intArrayOf(AppCompatDelegate.MODE_NIGHT_NO,AppCompatDelegate.MODE_NIGHT_YES,AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        AlertDialog.Builder(requireContext()).setTitle("Тема приложения").setSingleChoiceItems(arrayOf("Светлая","Тёмная","Системная"),modes.indexOf(AppSettings.theme(requireContext()))) { d, index -> d.dismiss(); AppSettings.setTheme(requireContext(),modes[index]) }.setNegativeButton("Отмена",null).show()
    }
    private fun notificationDialog() {
        val c = requireContext()
        AlertDialog.Builder(c).setTitle("Уведомления").setMessage("Сейчас: ${if (AppSettings.notifications(c) && BookingReminders.permitted(c)) "включены" else "выключены"}.\n\nЛокальное напоминание примерно за час до начала аренды. Android может отложить его доставку.")
            .setNegativeButton("Выключить") { _,_ -> AppSettings.setNotifications(c,false) }
            .setPositiveButton("Включить") { _,_ ->
                if (Build.VERSION.SDK_INT >= 33 && !BookingReminders.permitted(c)) notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                else if (BookingReminders.permitted(c)) { AppSettings.setNotifications(c,true); vm.refreshReminders() }
                else AlertDialog.Builder(c).setMessage("Разрешите уведомления DriveNext в настройках Android.").setPositiveButton("ОК",null).show()
            }.setNeutralButton("Закрыть",null).show()
    }
    private fun buildProfile(b: FragmentHomeBinding) {
        val p = FragmentProfileBinding.inflate(layoutInflater, b.catalogContent, true)
        profile = p
        p.profileBack.setOnClickListener { vm.back() }
        val chooseAvatar = View.OnClickListener { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        p.profileAvatar.setOnClickListener(chooseAvatar)
        p.profileChangePhoto.setOnClickListener(chooseAvatar)
        p.profileLogout.setOnClickListener {
            AlertDialog.Builder(requireContext()).setMessage("Выйти из профиля?")
                .setNegativeButton("Отмена", null).setPositiveButton("Выйти") { _, _ -> vm.signOut() }.show()
        }
    }
    private fun showAvatar(view: ImageView, bytes: ByteArray?) {
        if (renderedAvatar === bytes && bytes != null) return
        renderedAvatar = bytes
        val bitmap = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        if (bitmap != null) view.setImageBitmap(bitmap) else view.setImageResource(R.drawable.ic_lab2_avatar)
    }
    private fun hideKeyboard() {
        val v = view ?: return
        (requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0)
    }
    override fun onDestroyView() {
        dialog?.dismiss(); dialog = null
        rentalViews?.close(); rentalViews = null
        catalog?.carList?.adapter = null
        catalog = null; settings = null; profile = null; ownerViews = null; adapter = null
        binding = null; shown = null; renderedAvatar = null; displayedError = null
        super.onDestroyView()
    }
}
