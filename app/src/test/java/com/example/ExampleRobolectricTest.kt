package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.PpCategory
import com.example.data.ProfilePhotoBank
import com.example.viewmodel.MainViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("RCcreateFB", appName)
    }

    @Test
    fun `profile photo bank consumes index and never repeats`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val firstIdx = ProfilePhotoBank.currentIndex(context, PpCategory.MALE)
        val file = ProfilePhotoBank.generateUploadFile(context, PpCategory.MALE, firstIdx)
        assertTrue(file.exists())
        val nextIdx = ProfilePhotoBank.currentIndex(context, PpCategory.MALE)
        assertNotEquals(firstIdx, nextIdx)
        assertTrue(ProfilePhotoBank.getUsedIndices(context, PpCategory.MALE).contains(firstIdx))
        assertFalse(ProfilePhotoBank.getUsedIndices(context, PpCategory.MALE).contains(nextIdx))
    }

    @Test
    fun `uid check parses live and dead boxes accurately`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MainViewModel(app)
        val sp = app.getSharedPreferences("FBToolSecretStore", Context.MODE_PRIVATE)
        sp.edit().putString(
            "saved_excel_sheet_data_v12",
            "61550011223344,pass1,\"c_user=61550011223344\"\n61559988776655,pass2,\"c_user=61559988776655\"\n"
        ).commit()

        val vmReloaded = MainViewModel(app)
        vmReloaded.openDialog(com.example.viewmodel.ActiveDialog.SheetPreview)
        vmReloaded.startSheetUidCheck()
        assertTrue(vmReloaded.uiState.value.isUidCheckTabOpen)
        assertEquals(com.example.viewmodel.ActiveDialog.SheetPreview, vmReloaded.uiState.value.activeDialog)
        assertEquals(listOf("61550011223344", "61559988776655"), vmReloaded.uiState.value.uidCheckSubmittedList)

        vmReloaded.onUidCheckResultsUpdated(
            liveRaw = "61550011223344",
            deadRaw = "61559988776655",
            isFinished = false
        )
        assertEquals("LIVE", vmReloaded.uiState.value.uidCheckStatuses["61550011223344"])
        assertEquals("DEAD", vmReloaded.uiState.value.uidCheckStatuses["61559988776655"])
        assertEquals(1, vmReloaded.uiState.value.uidCheckLiveCount)
        assertEquals(1, vmReloaded.uiState.value.uidCheckDeadCount)
    }

    @Test
    fun `auto pp starts upload flow immediately without blocking`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MainViewModel(app)
        vm.startAutoPpUpload(PpCategory.MALE)
        assertTrue(vm.uiState.value.isAutoPpTabOpen)
        assertEquals(PpCategory.MALE, vm.uiState.value.autoPpCategory)
        vm.closeAutoPpTab()
        assertFalse(vm.uiState.value.isAutoPpTabOpen)
    }

    @Test
    fun `unmarkLocallyUsed restores photo index on failure`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val firstIdx = ProfilePhotoBank.currentIndex(context, PpCategory.NATURE)
        ProfilePhotoBank.generateUploadFile(context, PpCategory.NATURE, firstIdx)
        assertNotEquals(firstIdx, ProfilePhotoBank.currentIndex(context, PpCategory.NATURE))
        assertTrue(ProfilePhotoBank.getUsedIndices(context, PpCategory.NATURE).contains(firstIdx))

        ProfilePhotoBank.unmarkLocallyUsed(context, PpCategory.NATURE, firstIdx)
        assertEquals(firstIdx, ProfilePhotoBank.currentIndex(context, PpCategory.NATURE))
        assertFalse(ProfilePhotoBank.getUsedIndices(context, PpCategory.NATURE).contains(firstIdx))
    }

    @Test
    fun `auto pp failure rolls back and completion increments seq`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MainViewModel(app)
        val initialSeq = vm.uiState.value.autoPpCompletedSeq

        vm.startAutoPpUpload(PpCategory.FEMALE)
        assertTrue(vm.uiState.value.isAutoPpTabOpen)
        val deadline1 = System.currentTimeMillis() + 5000
        while (vm.uiState.value.autoPpFilePath.isEmpty() && System.currentTimeMillis() < deadline1) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            Thread.sleep(25)
        }
        assertTrue("Expected upload file to be prepared", vm.uiState.value.autoPpFilePath.isNotEmpty())
        val claimedIdx = vm.uiState.value.autoPpPhotoIndex
        assertTrue(ProfilePhotoBank.getUsedIndices(app, PpCategory.FEMALE).contains(claimedIdx))

        vm.onAutoPpFailed("Photo picker did not open")
        assertFalse(vm.uiState.value.isAutoPpTabOpen)
        val deadline2 = System.currentTimeMillis() + 5000
        while ((ProfilePhotoBank.getUsedIndices(app, PpCategory.FEMALE).contains(claimedIdx) || vm.uiState.value.autoPpCompletedSeq == initialSeq) && System.currentTimeMillis() < deadline2) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            Thread.sleep(25)
        }
        assertFalse(ProfilePhotoBank.getUsedIndices(app, PpCategory.FEMALE).contains(claimedIdx))
        assertEquals(claimedIdx, ProfilePhotoBank.currentIndex(app, PpCategory.FEMALE))
        val seqAfterFail = vm.uiState.value.autoPpCompletedSeq
        assertEquals(initialSeq + 1, seqAfterFail)

        vm.startAutoPpUpload(PpCategory.FEMALE)
        val deadline3 = System.currentTimeMillis() + 5000
        while (vm.uiState.value.autoPpFilePath.isEmpty() && System.currentTimeMillis() < deadline3) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            Thread.sleep(25)
        }
        assertTrue("Expected second upload file to be prepared", vm.uiState.value.autoPpFilePath.isNotEmpty())
        val claimedIdx2 = vm.uiState.value.autoPpPhotoIndex
        vm.onAutoPpCompleted()
        assertFalse(vm.uiState.value.isAutoPpTabOpen)
        assertEquals(seqAfterFail + 1, vm.uiState.value.autoPpCompletedSeq)
        assertTrue(ProfilePhotoBank.getUsedIndices(app, PpCategory.FEMALE).contains(claimedIdx2))

        kotlinx.coroutines.runBlocking {
            com.example.data.FirebaseManager.releaseUnclaimedPhotoKey(app, "female_$claimedIdx2")
        }
    }

    @Test
    fun `auto create gender persists and controls registration script`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MainViewModel(app)
        assertEquals("male", vm.uiState.value.autoCreateGender)

        val maleScript = vm.buildFbAutomationScript()
        assertTrue(maleScript.contains("input[name=\"sex\"][value=\"2\"]"))

        vm.setAutoCreateGender("female")
        assertEquals("female", vm.uiState.value.autoCreateGender)
        val femaleScript = vm.buildFbAutomationScript()
        assertTrue(femaleScript.contains("input[name=\"sex\"][value=\"1\"]"))

        val vmReloaded = MainViewModel(app)
        assertEquals("female", vmReloaded.uiState.value.autoCreateGender)

        vmReloaded.setAutoCreateGender("male")
        assertEquals("male", vmReloaded.uiState.value.autoCreateGender)
    }
}
