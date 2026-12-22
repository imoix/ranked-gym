"""Offline source boundary check. Run python -B tools/verify_module_boundaries26.py [checkout]."""
from pathlib import Path
import re
import sys

APP=Path("app/src/main/java/dev/rankedgym")
DOMAIN=Path("domain/src/main")
UI_PREFIX=("androidx.compose.","android.widget.","android.view.")
JAVA_GPU=("android.opengl.","android.graphics.")
NETWORK=("java.net.","okhttp","io.ktor.","retrofit")
ROOM=("androidx.room.","androidx.sqlite.")
RAW_HEALTH=("android.health.","androidx.health.")
WIDGET=("android.appwidget.",)
GATES={
    "Store.kt": UI_PREFIX + JAVA_GPU + RAW_HEALTH + WIDGET + NETWORK,
    "FoodJournal20.kt": UI_PREFIX + JAVA_GPU + RAW_HEALTH + WIDGET + NETWORK,
    "RecipeStorage21.kt": UI_PREFIX + JAVA_GPU + RAW_HEALTH + WIDGET + NETWORK,
    "HealthImportStorage24.kt": UI_PREFIX + JAVA_GPU + RAW_HEALTH + WIDGET + NETWORK,
    "Anatomy.kt": ROOM + RAW_HEALTH + WIDGET + NETWORK,
    "RigRenderAssets18.kt": ROOM + RAW_HEALTH + WIDGET + NETWORK,
    "Widgets23.kt": ("androidx.compose.",) + JAVA_GPU + RAW_HEALTH + NETWORK,
    "Water21Widgets.kt": ("androidx.compose.",) + JAVA_GPU + RAW_HEALTH + NETWORK,
    "NativeHealthProvider24.kt": UI_PREFIX + JAVA_GPU + WIDGET + NETWORK + ROOM,
    "NativeExerciseExport24.kt": UI_PREFIX + JAVA_GPU + WIDGET + NETWORK + ROOM,
    "AccessTools26.kt": NETWORK + ROOM + RAW_HEALTH + WIDGET + JAVA_GPU,
}
def forbidden_imports(text, banned):
    names=re.findall(r"^\s*import\s+([\w.]+)",text,re.MULTILINE)
    return [name for name in names if name.startswith(banned)]
def check(root):
    issues=[]
    def fail(path,message): issues.append(f"{path}: {message}")
    for p in (root/DOMAIN).rglob("*.kt"):
        for name in forbidden_imports(p.read_text(encoding="utf8"),("android.","androidx.")+NETWORK):
            fail(p.relative_to(root),f"JVM domain imports {name}")
    for file,banned in GATES.items():
        p=APP/file
        for name in forbidden_imports((root/p).read_text(encoding="utf8"),banned):
            fail(p,f"cross-boundary import {name}")
    _, _, names=next(iter(__import__("os").walk(root/APP)))
    for file in names:
        p=APP/file
        if p.suffix!=".kt": continue
        if re.search(r"(Fixture|Benchmark|SampleData|TestProfile|FakeDiary).*[.]kt$",file):
            fail(p,"synthetic source shipped in main")
        text=(root/p).read_text(encoding="utf8")
        if re.search(r"\bfun (CurlDemo|DebugSimulat\w*|SeedDemo\w*)\s*\(",text):
            fail(p,"test-only rig/simulation source declared in main")
    body=(root/APP/"BodyScene18.kt").read_text(encoding="utf8")
    if any(token in body for token in ("metricsVisible","CPU ms ×","BuildConfig.DEBUG")):
        fail(APP/"BodyScene18.kt","frame diagnostics surfaced in production UI")
    diagnostics=(root/APP/"AccessTools26.kt").read_text(encoding="utf8")
    if any(token in diagnostics for token in ("GymDb","Snapshot","HealthProvider","Build.MODEL","Build.FINGERPRINT",
        "Build.SERIAL","ANDROID_ID","readText(","getAccounts(","Log.","ClipData","ACTION_SEND","exception.message",
        "System.currentTimeMillis","Instant.now(","Uri.parse(")):
        fail(APP/"AccessTools26.kt","diagnostic consumes unapproved data or output path")
    if diagnostics.count(".launch(\"ranked-gym-diagnostics.txt\")")!=1 or diagnostics.count("openOutputStream(")!=1:
        fail(APP/"AccessTools26.kt","need exactly one explicit local file action")
    if 'authorised=frozen' not in diagnostics or 'uri!=null && exact!=null' not in diagnostics:
        fail(APP/"AccessTools26.kt","frozen preview/consent guard missing")
    if not (root/"app/src/androidTest/java/dev/rankedgym/CurlDemo26Fixture.kt").exists():
        fail(APP/"Technique.kt","expected isolated rig demo in androidTest")
    return issues

def self_test():
    assert forbidden_imports("import android.view.View\nimport kotlin.math.floor\n",UI_PREFIX)==["android.view.View"]
    assert forbidden_imports("import androidx.room.Entity as NotRoom\n",ROOM)==["androidx.room.Entity"]
    assert forbidden_imports("import dev.rankedgym.AndroidKernel\n",("android.",))==[]
    assert forbidden_imports("import okhttp3.OkHttpClient\n",NETWORK)==["okhttp3.OkHttpClient"]

if __name__=="__main__":
    self_test()
    root=Path(sys.argv[1]).resolve() if len(sys.argv)>1 else Path(__file__).resolve().parents[1]
    errors=check(root)
    if errors: raise SystemExit("\n".join(errors))
    print("OK: domain, feature dependencies, app diagnostics allowlist and test-only rig isolation")