import SwiftUI

@main
struct LyricSyncApp: App {
    @StateObject private var vm = AppViewModel()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(vm)
                .preferredColorScheme(vm.preferredColorScheme)
        }
    }
}
