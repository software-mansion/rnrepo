package org.rnrepo.tools.prebuilds

import com.android.build.api.dsl.JniLibsPackaging
import com.android.build.gradle.BaseExtension
import com.android.build.gradle.internal.dsl.PackagingOptions
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.component.ComponentSelector
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.gradle.api.artifacts.component.ProjectComponentSelector
import org.gradle.api.logging.Logger
import org.gradle.api.plugins.ExtensionContainer
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.io.TempDir
import java.io.File

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PrebuildsPluginHelperMethodsTest {
    private lateinit var mockProject: Project
    private lateinit var plugin: PrebuildsPlugin
    private lateinit var mockLogger: Logger

    @TempDir
    lateinit var tempDir: File

    @BeforeEach
    fun setUp() {
        mockProject = mockk<Project>()
        plugin = PrebuildsPlugin()
        mockLogger = mockk<Logger>(relaxed = true)

        every { mockProject.logger } returns mockLogger
    }

    fun setupPluginExecution(
        taskNames: List<String>,
        disableRnrepoValue: String? = null,
        hasNewArchEnabledProperty: Boolean? = null,
        newArchEnabledValue: String? = null,
    ): Project {
        val mockGradle = mockk<org.gradle.api.invocation.Gradle>()
        val mockStartParameter = mockk<org.gradle.StartParameter>()

        every { mockProject.gradle } returns mockGradle
        every { mockGradle.startParameter } returns mockStartParameter
        every { mockStartParameter.taskNames } returns taskNames
        every { mockProject.findProperty("DISABLE_RNREPO") } returns disableRnrepoValue
        every { mockProject.hasProperty("newArchEnabled") } returns (hasNewArchEnabledProperty ?: false)
        every { mockProject.property("newArchEnabled") } returns newArchEnabledValue

        return mockProject
    }

    @Test
    fun `shouldPluginExecute should return true when assemble* task has no DISABLE_RNREPO variables`() {
        // Given
        val mockProject = setupPluginExecution(listOf("assembleDebug"))
        val extension = PackagesManager()
        extension.reactNativeVersion = "0.76.0"

        // When
        val result =
            invokePrivateMethod<Boolean>(
                plugin,
                "shouldPluginExecute",
                arrayOf(Project::class.java, PackagesManager::class.java),
                mockProject,
                extension,
            )

        // Then
        assertThat(result).isTrue()
    }

    @Test
    fun `shouldPluginExecute should return false when task name does not match patterns and has no DISABLE_RNREPO variables`() {
        // Given
        val mockProject = setupPluginExecution(listOf("clearCache"))
        val extension = PackagesManager()
        extension.reactNativeVersion = "0.76.0"

        // When
        val result =
            invokePrivateMethod<Boolean>(
                plugin,
                "shouldPluginExecute",
                arrayOf(Project::class.java, PackagesManager::class.java),
                mockProject,
                extension,
            )

        // Then
        assertThat(result).isFalse()
    }

    @Test
    fun `shouldPluginExecute should return false when RN version is 076 and newArchEnabled is false`() {
        // Given
        val mockProject = setupPluginExecution(listOf("assembleDebug"), null, true, "false")
        val extension = PackagesManager()
        extension.reactNativeVersion = "0.76.0"

        // When
        val result =
            invokePrivateMethod<Boolean>(
                plugin,
                "shouldPluginExecute",
                arrayOf(Project::class.java, PackagesManager::class.java),
                mockProject,
                extension,
            )

        // Then
        assertThat(result).isFalse()
    }

    @Test
    fun `shouldPluginExecute should return true when RN version is 076 and newArchEnabled is not set`() {
        // Given
        val mockProject = setupPluginExecution(listOf("assembleDebug"), null, false)
        val extension = PackagesManager()
        extension.reactNativeVersion = "0.76.0"

        // When
        val result =
            invokePrivateMethod<Boolean>(
                plugin,
                "shouldPluginExecute",
                arrayOf(Project::class.java, PackagesManager::class.java),
                mockProject,
                extension,
            )

        // Then
        assertThat(result).isTrue()
    }

    @Test
    fun `shouldPluginExecute should return false when RN version is 072`() {
        // Given
        val mockProject = setupPluginExecution(listOf("assembleDebug"))
        val extension = PackagesManager()
        extension.reactNativeVersion = "0.72.0"

        // When
        val result =
            invokePrivateMethod<Boolean>(
                plugin,
                "shouldPluginExecute",
                arrayOf(Project::class.java, PackagesManager::class.java),
                mockProject,
                extension,
            )

        // Then
        assertThat(result).isFalse()
    }

    @Test
    fun `shouldPluginExecute should return false when task name does not match patterns and has DISABLE_RNREPO=true variable`() {
        // Given
        val mockProject = setupPluginExecution(listOf("clearCache"), "true")
        val extension = PackagesManager()
        extension.reactNativeVersion = "0.82.0"

        // When
        val result =
            invokePrivateMethod<Boolean>(
                plugin,
                "shouldPluginExecute",
                arrayOf(Project::class.java, PackagesManager::class.java),
                mockProject,
                extension,
            )

        // Then
        assertThat(result).isFalse()
    }

    @Test
    fun `getReactNativeRoot should find React Native directory with provided REACT_NATIVE_ROOT_DIR property`() {
        // Given
        every { mockProject.findProperty("REACT_NATIVE_ROOT_DIR") } returns tempDir.absolutePath

        // When
        val result = invokePrivateMethod<File>(plugin, "getReactNativeRoot", arrayOf(Project::class.java), mockProject)

        // Then
        assertThat(result).isEqualTo(tempDir)
    }

    @Test
    fun `getReactNativeRoot should find React Native directory by traversing up when no REACT_NATIVE_ROOT_DIR`() {
        // Given
        every { mockProject.findProperty("REACT_NATIVE_ROOT_DIR") } returns null
        every { mockProject.rootProject } returns mockProject

        val nodeModulesDir = File(tempDir, "node_modules")
        val reactNativeDir = File(nodeModulesDir, "react-native")
        reactNativeDir.mkdirs()

        val someSubDir = File(reactNativeDir, "some/sub/dir")
        someSubDir.mkdirs()
        every { mockProject.rootDir } returns someSubDir

        // When
        val result = invokePrivateMethod<File>(plugin, "getReactNativeRoot", arrayOf(Project::class.java), mockProject)

        // Then
        assertThat(result).isEqualTo(tempDir)
    }

    @Test
    fun `loadDenyList should parse config file correctly`() {
        // Given
        val extension = PackagesManager()
        val configFile = File(tempDir, "rnrepo.config.json")
        configFile.writeText(
            """
            {
                "denyList": {
                    "android": ["react-native-vector-icons", "react-native-image-picker"]
                }
            }
            """.trimIndent(),
        )
        setPrivateField(plugin, "REACT_NATIVE_ROOT_DIR", tempDir)

        // When
        invokePrivateMethod<Unit>(plugin, "loadDenyList", arrayOf(PackagesManager::class.java), extension)

        // Then
        assertThat(extension.denyList).containsExactlyInAnyOrder(
            "react-native-vector-icons",
            "react-native-image-picker",
        )
    }

    @Test
    fun `loadDenyList should handle missing config file gracefully`() {
        // Given
        val extension = PackagesManager()

        // Mock getReactNativeRoot to return tempDir (no config file created)
        mockkObject(plugin)
        every { plugin["getReactNativeRoot"](mockProject) } returns tempDir

        // When
        invokePrivateMethod<Unit>(plugin, "loadDenyList", arrayOf(PackagesManager::class.java), extension)

        // Then
        assertThat(extension.denyList).isEmpty()
    }

    @Test
    fun `loadDenyList should convert allowList into a denyList of non-allowed packages`() {
        // Given
        val extension = PackagesManager()
        extension.projectPackages =
            setOf(
                PackageItem("react-native-reanimated", "1.0.0", "react-native-reanimated"),
                PackageItem("react-native-screens", "1.0.0", "react-native-screens"),
                PackageItem("react-native-vector-icons", "1.0.0", "react-native-vector-icons"),
            )
        val configFile = File(tempDir, "rnrepo.config.json")
        configFile.writeText(
            """
            {
                "allowList": {
                    "android": ["react-native-reanimated", "react-native-screens"]
                }
            }
            """.trimIndent(),
        )
        setPrivateField(plugin, "REACT_NATIVE_ROOT_DIR", tempDir)

        // When
        invokePrivateMethod<Unit>(plugin, "loadDenyList", arrayOf(PackagesManager::class.java), extension)

        // Then
        assertThat(extension.denyList).containsExactlyInAnyOrder("react-native-vector-icons")
    }

    @Test
    fun `loadDenyList should not invert denyList when allowList is absent`() {
        // Given
        val extension = PackagesManager()
        extension.projectPackages =
            setOf(
                PackageItem("react-native-reanimated", "1.0.0", "react-native-reanimated"),
                PackageItem("react-native-vector-icons", "1.0.0", "react-native-vector-icons"),
            )
        val configFile = File(tempDir, "rnrepo.config.json")
        configFile.writeText(
            """
            {
                "denyList": {
                    "android": ["react-native-vector-icons"]
                }
            }
            """.trimIndent(),
        )
        setPrivateField(plugin, "REACT_NATIVE_ROOT_DIR", tempDir)

        // When
        invokePrivateMethod<Unit>(plugin, "loadDenyList", arrayOf(PackagesManager::class.java), extension)

        // Then
        assertThat(extension.denyList).containsExactlyInAnyOrder("react-native-vector-icons")
    }

    @Test
    fun `loadDenyList should leave denyList empty when allowList has no android key`() {
        // Given
        val extension = PackagesManager()
        extension.projectPackages =
            setOf(
                PackageItem("react-native-reanimated", "1.0.0", "react-native-reanimated"),
            )
        val configFile = File(tempDir, "rnrepo.config.json")
        configFile.writeText(
            """
            {
                "allowList": {
                    "ios": ["react-native-reanimated"]
                }
            }
            """.trimIndent(),
        )
        setPrivateField(plugin, "REACT_NATIVE_ROOT_DIR", tempDir)

        // When
        invokePrivateMethod<Unit>(plugin, "loadDenyList", arrayOf(PackagesManager::class.java), extension)

        // Then
        assertThat(extension.denyList).isEmpty()
    }

    @Test
    fun `loadDenyList should deny all packages when allowList android is empty`() {
        // Given
        val extension = PackagesManager()
        extension.projectPackages =
            setOf(
                PackageItem("react-native-reanimated", "1.0.0", "react-native-reanimated"),
                PackageItem("react-native-screens", "1.0.0", "react-native-screens"),
            )
        val configFile = File(tempDir, "rnrepo.config.json")
        configFile.writeText(
            """
            {
                "allowList": {
                    "android": []
                }
            }
            """.trimIndent(),
        )
        setPrivateField(plugin, "REACT_NATIVE_ROOT_DIR", tempDir)

        // When
        invokePrivateMethod<Unit>(plugin, "loadDenyList", arrayOf(PackagesManager::class.java), extension)

        // Then
        assertThat(extension.denyList).containsExactlyInAnyOrder(
            "react-native-reanimated",
            "react-native-screens",
        )
    }

    @Test
    fun `deniedReason should name the denying rule for denied packages`() {
        // Given
        val extension = PackagesManager()
        extension.denyList = setOf("react-native-vector-icons", "react-native-image-picker")

        // When
        val result1 =
            invokePrivateMethod<String?>(
                plugin,
                "deniedReason",
                arrayOf(String::class.java, PackagesManager::class.java),
                "react-native-vector-icons",
                extension,
            )
        val result2 =
            invokePrivateMethod<String?>(
                plugin,
                "deniedReason",
                arrayOf(String::class.java, PackagesManager::class.java),
                "react-native-reanimated",
                extension,
            )
        val result3 =
            invokePrivateMethod<String?>(
                plugin,
                "deniedReason",
                arrayOf(String::class.java, PackagesManager::class.java),
                "expo-camera",
                extension,
            )

        // Then
        assertThat(result1).isEqualTo("deny list")
        assertThat(result2).isNull()
        assertThat(result3).isEqualTo("built-in Expo exclusion")
    }

    @Test
    fun `matchesPackageSelector should not match package name prefixes`() {
        // Given
        val appPackage = PackageItem("react-native-firebase_app", "23.8.8", "@react-native-firebase/app")
        val appCheckPackage = PackageItem("react-native-firebase_app-check", "23.8.8", "@react-native-firebase/app-check")

        val appCheckProjectSelector = mockk<ProjectComponentSelector>()
        every { appCheckProjectSelector.projectPath } returns ":react-native-firebase_app-check"

        val appProjectSelector = mockk<ProjectComponentSelector>()
        every { appProjectSelector.projectPath } returns ":react-native-firebase_app"

        val appCheckModuleSelector = mockk<ModuleComponentSelector>()
        every { appCheckModuleSelector.module } returns "react-native-firebase_app-check"

        // When
        val appMatchesAppCheckProject =
            invokePrivateMethod<Boolean>(
                plugin,
                "matchesPackageSelector",
                arrayOf(ComponentSelector::class.java, PackageItem::class.java),
                appCheckProjectSelector,
                appPackage,
            )
        val appCheckMatchesAppCheckProject =
            invokePrivateMethod<Boolean>(
                plugin,
                "matchesPackageSelector",
                arrayOf(ComponentSelector::class.java, PackageItem::class.java),
                appCheckProjectSelector,
                appCheckPackage,
            )
        val appMatchesAppProject =
            invokePrivateMethod<Boolean>(
                plugin,
                "matchesPackageSelector",
                arrayOf(ComponentSelector::class.java, PackageItem::class.java),
                appProjectSelector,
                appPackage,
            )
        val appMatchesAppCheckModule =
            invokePrivateMethod<Boolean>(
                plugin,
                "matchesPackageSelector",
                arrayOf(ComponentSelector::class.java, PackageItem::class.java),
                appCheckModuleSelector,
                appPackage,
            )
        val appCheckMatchesAppCheckModule =
            invokePrivateMethod<Boolean>(
                plugin,
                "matchesPackageSelector",
                arrayOf(ComponentSelector::class.java, PackageItem::class.java),
                appCheckModuleSelector,
                appCheckPackage,
            )

        // Then
        assertThat(appMatchesAppCheckProject).isFalse()
        assertThat(appCheckMatchesAppCheckProject).isTrue()
        assertThat(appMatchesAppProject).isTrue()
        assertThat(appMatchesAppCheckModule).isFalse()
        assertThat(appCheckMatchesAppCheckModule).isTrue()
    }

    private fun buildPropertiesCheckFailureReason(
        properties: Map<String, String>,
        packageItem: PackageItem =
            PackageItem("react-native-async-storage_async-storage", "2.2.0", "@react-native-async-storage/async-storage"),
    ): String? {
        val project = mockk<Project>()
        every { project.findProperty(any()) } answers { properties[firstArg()] }
        return invokePrivateMethod<String?>(
            plugin,
            "specificCheckFailureReason",
            arrayOf(PackageItem::class.java, PackagesManager::class.java, Set::class.java, Project::class.java),
            packageItem,
            PackagesManager(),
            mutableSetOf<PackageItem>(),
            project,
        )
    }

    @Test
    fun `specificCheckFailureReason should fall back when a build property differs from the prebuilt's`() {
        val result = buildPropertiesCheckFailureReason(mapOf("AsyncStorage_useNextStorage" to "true"))

        assertThat(result).isEqualTo("AsyncStorage_useNextStorage=true differs from the prebuilt's build")
    }

    @Test
    fun `specificCheckFailureReason should fall back when edgeToEdgeEnabled is set for keyboard-controller`() {
        val keyboardController =
            PackageItem("react-native-keyboard-controller", "1.22.8", "react-native-keyboard-controller")

        val result = buildPropertiesCheckFailureReason(mapOf("edgeToEdgeEnabled" to "true"), keyboardController)

        assertThat(result).isEqualTo("edgeToEdgeEnabled=true differs from the prebuilt's build")
    }

    @Test
    fun `specificCheckFailureReason should keep the prebuilt when build properties match it`() {
        val result = buildPropertiesCheckFailureReason(mapOf("AsyncStorage_db_size_in_MB" to "6"))

        assertThat(result).isNull()
    }

    @Test
    fun `specificCheckFailureReason should keep the prebuilt when no build property is set`() {
        val result = buildPropertiesCheckFailureReason(emptyMap())

        assertThat(result).isNull()
    }

    @Test
    fun `specificCheckFailureReason should handle react-native-reanimated with worklets`() {
        // Given
        val extension = PackagesManager()
        val reanimatedPackage = PackageItem("react-native-reanimated", "4.2.0", "react-native-reanimated")
        val workletsPackage = PackageItem("react-native-worklets", "1.0.0", "react-native-worklets")
        extension.projectPackages = setOf(reanimatedPackage, workletsPackage)
        val supportedPackages = mutableSetOf<PackageItem>()
        val project = mockk<Project>()

        // When
        val result =
            invokePrivateMethod<String?>(
                plugin,
                "specificCheckFailureReason",
                arrayOf(PackageItem::class.java, PackagesManager::class.java, Set::class.java, Project::class.java),
                reanimatedPackage,
                extension,
                supportedPackages,
                project,
            )

        // Then
        assertThat(result).isNull()
        assertThat(reanimatedPackage.classifier).isEqualTo("-worklets1.0.0")
    }

    @Test
    fun `specificCheckFailureReason should handle react-native-reanimated without worklets`() {
        // Given
        val extension = PackagesManager()
        val reanimatedPackage = PackageItem("react-native-reanimated", "4.2.0", "react-native-reanimated")
        extension.projectPackages = setOf(reanimatedPackage)
        val supportedPackages = mutableSetOf<PackageItem>()
        val mockProject = setupPluginExecution(listOf("assembleDebug"), null, false)

        // When
        val result =
            invokePrivateMethod<String?>(
                plugin,
                "specificCheckFailureReason",
                arrayOf(PackageItem::class.java, PackagesManager::class.java, Set::class.java, Project::class.java),
                reanimatedPackage,
                extension,
                supportedPackages,
                mockProject,
            )

        // Then
        assertThat(result).isEqualTo("requires react-native-worklets in the project")
    }

    @Test
    fun `specificCheckFailureReason should handle react-native-reanimated4-3-0 without worklets`() {
        // Given
        val extension = PackagesManager()
        val reanimatedPackage = PackageItem("react-native-reanimated", "4.5.0", "react-native-reanimated")
        extension.projectPackages = setOf(reanimatedPackage)
        val supportedPackages = mutableSetOf<PackageItem>()
        val mockProject = setupPluginExecution(listOf("assembleDebug"), null, false)

        // When
        val result =
            invokePrivateMethod<String?>(
                plugin,
                "specificCheckFailureReason",
                arrayOf(PackageItem::class.java, PackagesManager::class.java, Set::class.java, Project::class.java),
                reanimatedPackage,
                extension,
                supportedPackages,
                mockProject,
            )

        // Then
        assertThat(result).isNull()
    }

    @Test
    fun `specificCheckFailureReason should handle react-native-reanimated3 without worklets`() {
        // Given
        val extension = PackagesManager()
        val reanimatedPackage = PackageItem("react-native-reanimated", "3.5.0", "react-native-reanimated")
        extension.projectPackages = setOf(reanimatedPackage)
        val supportedPackages = mutableSetOf<PackageItem>()
        val mockProject = setupPluginExecution(listOf("assembleDebug"), null, false)

        // When
        val result =
            invokePrivateMethod<String?>(
                plugin,
                "specificCheckFailureReason",
                arrayOf(PackageItem::class.java, PackagesManager::class.java, Set::class.java, Project::class.java),
                reanimatedPackage,
                extension,
                supportedPackages,
                mockProject,
            )

        // Then
        assertThat(result).isNull()
    }

    @Test
    fun `specificCheckFailureReason should handle react-native-gesture-handler dependencies`() {
        // Given
        val extension = PackagesManager()
        val gestureHandlerPackage = PackageItem("react-native-gesture-handler", "2.8.0", "react-native-gesture-handler")
        val reanimatedPackage = PackageItem("react-native-reanimated", "3.5.0", "react-native-reanimated")
        val svgPackage = PackageItem("react-native-svg", "13.0.0", "react-native-svg")
        extension.projectPackages = setOf(gestureHandlerPackage, reanimatedPackage, svgPackage)
        val supportedPackages = mutableSetOf<PackageItem>()
        val mockProject = setupPluginExecution(listOf("assembleDebug"), null, false)

        // When
        val result =
            invokePrivateMethod<String?>(
                plugin,
                "specificCheckFailureReason",
                arrayOf(PackageItem::class.java, PackagesManager::class.java, Set::class.java, Project::class.java),
                gestureHandlerPackage,
                extension,
                supportedPackages,
                mockProject,
            )

        // Then
        assertThat(result).isNull()
    }

    @Test
    fun `specificCheckFailureReason should allow react-native-worklets with expo55 in release build`() {
        // Given
        val extension = PackagesManager()
        val workletsPackage = PackageItem("react-native-worklets", "1.0.0", "react-native-worklets")
        val expoPackage = PackageItem("expo", "55.0.0", "expo")
        extension.projectPackages = setOf(workletsPackage, expoPackage)
        // expo-modules-core is not prebuilt
        val supportedPackages = mutableSetOf<PackageItem>()
        val mockProject = setupPluginExecution(listOf("assembleRelease"), null, false)

        // When
        val result =
            invokePrivateMethod<String?>(
                plugin,
                "specificCheckFailureReason",
                arrayOf(PackageItem::class.java, PackagesManager::class.java, Set::class.java, Project::class.java),
                workletsPackage,
                extension,
                supportedPackages,
                mockProject,
            )

        // Then
        assertThat(result).isNull()
    }

    @Test
    fun `specificCheckFailureReason should deny react-native-worklets with expo55 in debug build`() {
        // Given
        val extension = PackagesManager()
        val workletsPackage = PackageItem("react-native-worklets", "1.0.0", "react-native-worklets")
        val expoPackage = PackageItem("expo", "55.0.0", "expo")
        extension.projectPackages = setOf(workletsPackage, expoPackage)
        // expo-modules-core is not prebuilt
        val supportedPackages = mutableSetOf<PackageItem>()
        val mockProject = setupPluginExecution(listOf("assembleDebug"), null, false)

        // When
        val result =
            invokePrivateMethod<String?>(
                plugin,
                "specificCheckFailureReason",
                arrayOf(PackageItem::class.java, PackagesManager::class.java, Set::class.java, Project::class.java),
                workletsPackage,
                extension,
                supportedPackages,
                mockProject,
            )

        // Then
        assertThat(result).isNotNull()
    }

    @Test
    fun `getPackageNameAndVersion should parse package json correctly`() {
        // Given
        val packageJson = File(tempDir, "package.json")
        packageJson.writeText(
            """
            {
                "name": "@react-native-community/slider",
                "version": "4.4.2"
            }
            """.trimIndent(),
        )

        // When
        val result = invokePrivateMethod<PackageItem?>(plugin, "getPackageNameAndVersion", arrayOf(File::class.java), packageJson)

        // Then
        assertThat(result).isNotNull
        assertThat(result?.name).isEqualTo("react-native-community_slider")
        assertThat(result?.version).isEqualTo("4.4.2")
        assertThat(result?.classifier).isEmpty()
    }

    @Test
    fun `getPackageNameAndVersion should handle missing package json`() {
        // Given
        val nonExistentFile = File(tempDir, "nonexistent.json")

        // When
        val result = invokePrivateMethod<PackageItem?>(plugin, "getPackageNameAndVersion", arrayOf(File::class.java), nonExistentFile)

        // Then
        assertThat(result).isNull()
    }

    @Test
    fun `stripVersionToCore should handle react-native version`() {
        // Given
        val version = "0.81.5"

        // When
        val result = invokePrivateMethod<String>(plugin, "stripVersionToCore", arrayOf(String::class.java), version)

        // Then
        assertThat(result).isEqualTo("0.81.5")
    }

    @Test
    fun `stripVersionToCore should handle react-native-tvos version`() {
        // Given
        val version = "0.81.5-0"

        // When
        val result = invokePrivateMethod<String>(plugin, "stripVersionToCore", arrayOf(String::class.java), version)

        // Then
        assertThat(result).isEqualTo("0.81.5")
    }

    @Test
    fun `loadDenyList should throw when both denyList and allowList are configured`() {
        // Given
        val extension = PackagesManager()
        val configFile = File(tempDir, "rnrepo.config.json")
        configFile.writeText(
            """
            {
                "denyList": {
                    "android": ["react-native-vector-icons"]
                },
                "allowList": {
                    "android": ["react-native-reanimated"]
                }
            }
            """.trimIndent(),
        )
        setPrivateField(plugin, "REACT_NATIVE_ROOT_DIR", tempDir)

        // When / Then
        assertThatThrownBy {
            invokePrivateMethod<Unit>(plugin, "loadDenyList", arrayOf(PackagesManager::class.java), extension)
        }.hasCauseInstanceOf(GradleException::class.java)
            .cause()
            .hasMessageContaining("Both 'denyList' and 'allowList'")

        assertThat(extension.denyList).isEmpty()
    }

    @Test
    fun `loadDenyList should not throw when allowList and denyList target different platforms`() {
        // Given an allowList for iOS and a denyList for Android (different platforms)
        val extension = PackagesManager()
        val configFile = File(tempDir, "rnrepo.config.json")
        configFile.writeText(
            """
            {
                "denyList": {
                    "android": ["react-native-vector-icons"]
                },
                "allowList": {
                    "ios": ["react-native-reanimated"]
                }
            }
            """.trimIndent(),
        )
        setPrivateField(plugin, "REACT_NATIVE_ROOT_DIR", tempDir)

        // When
        invokePrivateMethod<Unit>(plugin, "loadDenyList", arrayOf(PackagesManager::class.java), extension)

        // Then the Android denyList is applied and no exception is thrown
        assertThat(extension.denyList).containsExactly("react-native-vector-icons")
    }

    @Test
    fun `latestRevisionSelector should build a right-open range for a standard version`() {
        // Given
        val version = "15.15.5"

        // When
        val result = invokePrivateMethod<String>(plugin, "latestRevisionSelector", arrayOf(String::class.java), version)

        // Then the range matches the bare version and every 15.15.5.N revision, but not 15.15.6
        assertThat(result).isEqualTo("[15.15.5,15.15.6)")
    }

    @Test
    fun `latestRevisionSelector should correctly increment a multi-digit last segment`() {
        // Given a version whose patch segment has more than one digit
        val version = "1.2.33"

        // When
        val result = invokePrivateMethod<String>(plugin, "latestRevisionSelector", arrayOf(String::class.java), version)

        // Then the whole segment is parsed numerically (33 -> 34), not lexicographically
        assertThat(result).isEqualTo("[1.2.33,1.2.34)")
    }

    @Test
    fun `latestRevisionSelector should carry over when the last segment is all nines`() {
        // Given
        val version = "1.2.99"

        // When
        val result = invokePrivateMethod<String>(plugin, "latestRevisionSelector", arrayOf(String::class.java), version)

        // Then
        assertThat(result).isEqualTo("[1.2.99,1.2.100)")
    }

    @Test
    fun `latestRevisionSelector should build a range for a two-segment version`() {
        // Given
        val version = "1.2"

        // When
        val result = invokePrivateMethod<String>(plugin, "latestRevisionSelector", arrayOf(String::class.java), version)

        // Then
        assertThat(result).isEqualTo("[1.2,1.3)")
    }

    @Test
    fun `latestRevisionSelector should fall back to the exact version for a prerelease`() {
        // Given a version whose last segment is not a plain integer
        val version = "1.2.3-beta"

        // When
        val result = invokePrivateMethod<String>(plugin, "latestRevisionSelector", arrayOf(String::class.java), version)

        // Then no range is built (the segment "3-beta" is not numeric), so the exact version is used
        assertThat(result).isEqualTo("1.2.3-beta")
    }

    @Test
    fun `latestRevisionSelector should fall back to the exact version for a tvos-style version`() {
        // Given
        val version = "0.81.5-0"

        // When
        val result = invokePrivateMethod<String>(plugin, "latestRevisionSelector", arrayOf(String::class.java), version)

        // Then the last segment "5-0" is not a plain integer, so the exact version is used
        assertThat(result).isEqualTo("0.81.5-0")
    }

    @Test
    fun `latestRevisionSelector should fall back to the exact version when there is no dot`() {
        // Given
        val version = "15"

        // When
        val result = invokePrivateMethod<String>(plugin, "latestRevisionSelector", arrayOf(String::class.java), version)

        // Then
        assertThat(result).isEqualTo("15")
    }

    private fun setupAndroidPackaging(): MutableSet<String> {
        val pickFirsts = mutableSetOf<String>()
        val jniLibs = mockk<JniLibsPackaging>()
        every { jniLibs.pickFirsts } returns pickFirsts
        val packagingOptions = mockk<PackagingOptions>()
        every { packagingOptions.jniLibs } returns jniLibs
        val androidExtension = mockk<BaseExtension>()
        every { androidExtension.packagingOptions } returns packagingOptions
        val extensions = mockk<ExtensionContainer>()
        every { extensions.getByName("android") } returns androidExtension
        every { mockProject.extensions } returns extensions
        return pickFirsts
    }

    private fun configurePickFirsts(extension: PackagesManager) {
        invokePrivateMethod<Unit>(
            plugin,
            "configurePickFirsts",
            arrayOf(Project::class.java, PackagesManager::class.java),
            mockProject,
            extension,
        )
    }

    private fun workletsPickFirsts(): List<String> = listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64").map { "lib/$it/libworklets.so" }

    @Test
    fun `configurePickFirsts should add the provider library when the provider is from sources and a consumer is prebuilt`() {
        // Given react-native-worklets falls back to sources while the prebuilt gesture-handler AAR bundles libworklets.so
        val pickFirsts = setupAndroidPackaging()
        val worklets = PackageItem("react-native-worklets", "0.12.1", "react-native-worklets")
        val gestureHandler = PackageItem("react-native-gesture-handler", "3.3.0", "react-native-gesture-handler")
        val reanimated = PackageItem("react-native-reanimated", "4.6.0", "react-native-reanimated")
        val extension = PackagesManager()
        extension.projectPackages = setOf(worklets, gestureHandler, reanimated)
        extension.supportedPackages = setOf(gestureHandler)

        // When
        configurePickFirsts(extension)

        // Then
        assertThat(pickFirsts).containsExactlyInAnyOrderElementsOf(workletsPickFirsts())
    }

    @Test
    fun `configurePickFirsts should add the provider library when the provider is prebuilt`() {
        // Given
        val pickFirsts = setupAndroidPackaging()
        val worklets = PackageItem("react-native-worklets", "0.13.0", "react-native-worklets")
        val reanimated = PackageItem("react-native-reanimated", "4.7.0", "react-native-reanimated")
        val extension = PackagesManager()
        extension.projectPackages = setOf(worklets, reanimated)
        extension.supportedPackages = setOf(worklets)

        // When
        configurePickFirsts(extension)

        // Then
        assertThat(pickFirsts).containsExactlyInAnyOrderElementsOf(workletsPickFirsts())
    }

    @Test
    fun `configurePickFirsts should not touch packaging when no provider is in the project`() {
        // Given
        val pickFirsts = setupAndroidPackaging()
        val screens = PackageItem("react-native-screens", "4.0.0", "react-native-screens")
        val extension = PackagesManager()
        extension.projectPackages = setOf(screens)
        extension.supportedPackages = setOf(screens)

        // When
        configurePickFirsts(extension)

        // Then
        assertThat(pickFirsts).isEmpty()
    }

    @Test
    fun `configurePickFirsts should not touch packaging when nothing is prebuilt`() {
        // Given everything builds from sources, so there is a single copy of each library
        val pickFirsts = setupAndroidPackaging()
        val worklets = PackageItem("react-native-worklets", "0.12.1", "react-native-worklets")
        val extension = PackagesManager()
        extension.projectPackages = setOf(worklets)
        extension.supportedPackages = emptySet()

        // When
        configurePickFirsts(extension)

        // Then
        assertThat(pickFirsts).isEmpty()
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> invokePrivateMethod(
        target: Any,
        methodName: String,
        parameterTypes: Array<Class<*>>,
        vararg args: Any,
    ): T {
        val method = target.javaClass.getDeclaredMethod(methodName, *parameterTypes)
        method.isAccessible = true
        return method.invoke(target, *args) as T
    }

    private fun setPrivateField(
        target: Any,
        fieldName: String,
        value: Any,
    ) {
        val field = target.javaClass.getDeclaredField(fieldName)
        field.isAccessible = true
        field.set(target, value)
    }
}
