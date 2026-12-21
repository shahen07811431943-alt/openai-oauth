pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral() } }
rootProject.name = "TermuxChatGPT"
include(":app", ":termux-shared", ":terminal-emulator", ":terminal-view")
project(":app").projectDir = file("third_party/termux-app/app")
project(":termux-shared").projectDir = file("third_party/termux-app/termux-shared")
project(":terminal-emulator").projectDir = file("third_party/termux-app/terminal-emulator")
project(":terminal-view").projectDir = file("third_party/termux-app/terminal-view")
