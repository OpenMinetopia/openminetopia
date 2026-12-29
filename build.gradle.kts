plugins {
    java
    id("io.freefair.lombok") version "9.5.0"
    id("com.gradleup.shadow") version "9.4.1"
    id("io.papermc.paperweight.userdev") version "2.0.0-beta.21"
    id("maven-publish")
    id("xyz.jpenilla.run-paper") version "3.0.2"
    id("com.modrinth.minotaur") version "2.10.0"
}

val minecraftVersions = listOf("26.3", "26.4", "26.4.1")
val buildNumber: String? = System.getenv("BUILD_NUMBER")

group = "nl.openminetopia"
version = "1.6.0" + (buildNumber?.let { "-SNAPSHOT-$it" } ?: "")

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://oss.sonatype.org/content/groups/public/")
    maven("https://repo.aikar.co/content/groups/aikar/")
    maven("https://jitpack.io")
    maven("https://repo.extendedclip.com/content/repositories/placeholderapi/")
    maven("https://maven.enginehub.org/repo/")
    maven("https://repo.skriptlang.org/releases")
    maven("https://maven.citizensnpcs.co/repo")
    maven("https://repo.fancyinnovations.com/releases")
    maven("https://dist.labymod.net/api/v1/maven/release/")
    maven("https://repo.triumphteam.dev/snapshots/")
    maven("https://repo.codemc.io/repository/maven-public/")
}

dependencies {
    /* Paper */
    paperweight.paperDevBundle("${minecraftVersions.first()}.build.+")

    /* Configuration */
    implementation("org.spongepowered:configurate-yaml:4.2.0")

    /* Database */
    compileOnly("com.zaxxer:HikariCP:7.0.2")
    compileOnly("mysql:mysql-connector-java:8.0.33")
    compileOnly("org.mariadb.jdbc:mariadb-java-client:3.5.3")
    compileOnly("org.xerial:sqlite-jdbc:3.49.1.0")
    implementation("com.github.Mindgamesnl:storm:e1f961b480") {
        exclude(group = "org.projectlombok", module = "lombok-maven")
    }

    /* Command Framework */
    implementation("co.aikar:acf-paper:0.5.1-SNAPSHOT")

    /* Scoreboard */
    val scoreboardLibraryVersion = "2.8.2"
    implementation("net.megavex:scoreboard-library-api:$scoreboardLibraryVersion")
    runtimeOnly("net.megavex:scoreboard-library-implementation:$scoreboardLibraryVersion")

    /* PlaceholderAPI */
    compileOnly("me.clip:placeholderapi:2.12.3")

    /* WorldGuard */
    compileOnly("com.sk89q.worldguard:worldguard-bukkit:7.0.18") {
        exclude("com.google.guava", "guava")
        exclude("com.google.code.gson", "gson")
        exclude("it.unimi.dsi", "fastutil")
    }

    /* Module Manager */
    implementation("com.github.duranaaron.ModuleManager:spigot:287350ddac")

    /* PersistentData addons */
    implementation("com.jeff-media:custom-block-data:2.2.5")
    implementation("com.jeff-media:MorePersistentDataTypes:2.4.0")

    /* TriumphGUI */
    implementation("dev.triumphteam:triumph-gui-paper:3.1.13-SNAPSHOT")

    /* bStats */
    implementation("org.bstats:bstats-bukkit:3.1.0")

    /* Vault */
    compileOnly("com.github.MilkBowl:VaultAPI:1.7.1") {
        exclude(group = "org.bukkit", module = "bukkit")
    }

    /* Skript */
    compileOnly("com.github.SkriptLang:Skript:2.16.1")

    /* Rest API & Portal dependencies */
    val vertxVersion = "5.0.5"
    compileOnly("io.vertx:vertx-core:$vertxVersion")
    compileOnly("io.vertx:vertx-web:$vertxVersion")
    compileOnly("io.vertx:vertx-web-client:$vertxVersion")

    compileOnly("net.objecthunter:exp4j:0.4.8")

    /* Npcs */
    compileOnly("net.citizensnpcs:citizensapi:2.0.43-SNAPSHOT")
    compileOnly("de.oliver:FancyNpcs:2.11.0")

    /* Labymod */
    compileOnly("net.labymod.serverapi:server-bukkit:1.0.13")

    /* QualityArmory Compatibility */
    compileOnly("me.zombie_striker:QualityArmory:2.1.3")

    /* Tests */
    testImplementation(platform("org.junit:junit-bom:5.13.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val targetJavaVersion = 25
java {
    val javaVersion = JavaVersion.toVersion(targetJavaVersion)
    sourceCompatibility = javaVersion
    targetCompatibility = javaVersion

    if (JavaVersion.current() < javaVersion) {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(targetJavaVersion))
        }
    }
}

tasks {
    runServer {
        minecraftVersion(minecraftVersions.first())
        jvmArgs("-Dcom.mojang.eula.agree=true", "-Dfile.encoding=UTF-8")
        downloadPlugins {
            github("MilkBowl", "Vault", "1.7.3", "Vault.jar")
            hangar("PlaceholderAPI", "2.12.3")
            modrinth("WorldGuard", "7.0.18")
            modrinth("WorldEdit", "F5ea2ov3")
            modrinth("qualityarmory", "2.1.3") // dev
        }
    }

    compileJava {
        options.encoding = "UTF-8"
        options.compilerArgs.add("-parameters")
        //  options.isFork = true
        //  options.forkOptions.executable = "javac"

        if (targetJavaVersion >= 10 || JavaVersion.current().isJava10Compatible) {
            options.release.set(targetJavaVersion)
        }
    }

    test {
        useJUnitPlatform()
    }

    processResources {
        val props = mapOf("version" to version, "apiVersion" to minecraftVersions.first())
        inputs.properties(props)
        filteringCharset = "UTF-8"
        filesMatching("paper-plugin.yml") {
            expand(props)
        }
    }

    shadowJar {
        archiveFileName.set(rootProject.name + "-" + rootProject.version + ".jar")

        relocate("org.spongepowered.configurate", "nl.openminetopia.shaded.configurate")
        relocate("io.leangen.geantyref", "nl.openminetopia.shaded.geantyref")
        relocate("co.aikar.commands", "nl.openminetopia.shaded.acf")
        relocate("co.aikar.locales", "nl.openminetopia.shaded.locales")
        relocate("net.megavex.scoreboardlibrary", "nl.openminetopia.shaded.scoreboard")
        relocate("com.jeff_media.customblockdata", "nl.openminetopia.shaded.customblockdata")
        relocate("com.jeff_media.morepersistentdatatypes", "nl.openminetopia.shaded.morepersistentdatatypes")
        relocate("dev.triumphteam.gui", "nl.openminetopia.shaded.gui")
        relocate("org.bstats", "nl.openminetopia.shaded.bstats")
    }

    build {
        dependsOn("publishToMavenLocal")
        dependsOn(shadowJar)
    }
}

modrinth {
    projectId = "openminetopia"
    versionName = "OpenMinetopia ${project.version}"
    versionType = if (buildNumber != null) "alpha" else "release"
    changelog = System.getenv("CHANGELOG").orEmpty()
    uploadFile.set(tasks.shadowJar)
    gameVersions = minecraftVersions
    loaders = listOf("paper")
    dependencies {
        required.project("worldedit")
        required.project("worldguard")
        optional.project("placeholderapi")
        optional.project("skript")
        optional.project("fancynpcs")
        optional.project("qualityarmory")
    }
}

publishing {
    publications {
        create<MavenPublication>("api") {
            groupId = "nl.openminetopia"
            artifactId = "api"
            version = version.toString()
        }
    }
}