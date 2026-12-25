"""Check the first-launch wizard can be replayed without changing its persisted state."""
from pathlib import Path

ui = Path(__file__).resolve().parents[1] / "app/src/main/kotlin/com/lijinmu/arashi/ui"
wizard = (ui / "SetupWizard.kt").read_text()
routes = (ui / "ArashiRoutes.kt").read_text()
settings = (ui / "PreferencePages.kt").read_text()
home = (ui / "HomePage.kt").read_text()
assert 'Link("重新运行设置向导")' in settings
assert 'Link("关于 Arashi"' not in settings
assert 'Link("关于 Arashi"' in home
assert 'onAbout = { open(ArashiRoute.About) }' in routes
assert 'onSetupWizard = { open(ArashiRoute.SetupWizard) }' in routes
assert 'ArashiRoute.SetupWizard -> SetupWizard(a, replay = true, finish = back)' in routes
assert 'else SetupWizard(a) {' in wizard
assert 'if (replay) Step.Welcome' in wizard
assert '!replay && prefs.getBoolean("skip_module", false)' in wizard
assert 'if (!replay) prefs.edit().putString("step", step.name).apply()' in wizard
assert 'if (!replay) prefs.edit().putBoolean("skip_module", skippedModule).apply()' in wizard
assert 'Step.Done -> finish()' in wizard and 'Step.Welcome -> finish()' in wizard
print("PASS: settings entry, navigation, fresh replay and isolated first-launch progress")
