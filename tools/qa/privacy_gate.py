"""Host-side review only; no network, APK launch or user data. Source/merged manifests are not runtime traffic captures."""
from pathlib import Path
import argparse, hashlib, json,re,xml.etree.ElementTree as ET
A="{http://schemas.android.com/apk/res/android}"
D={"root","file","database","sharedpref","device_root","device_file","device_database","device_sharedpref","external"}
HEALTH={"READ_SLEEP","READ_HEART_RATE","READ_HEART_RATE_VARIABILITY","READ_STEPS","READ_WEIGHT","READ_BODY_FAT","READ_LEAN_BODY_MASS","WRITE_EXERCISE"}
EXPECTED={"android.permission."+p for p in ["POST_NOTIFICATIONS","CAMERA","RECEIVE_BOOT_COMPLETED","SCHEDULE_EXACT_ALARM","USE_BIOMETRIC","USE_FINGERPRINT","WAKE_LOCK","FOREGROUND_SERVICE","FOREGROUND_SERVICE_DATA_SYNC","ACCESS_NETWORK_STATE"]}|{"android.permission.health."+i for i in HEALTH}|{"dev.rankedgym.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"}
def manifest_info(path):
    x=ET.parse(path).getroot();app=x.find("application");perms=sorted({n.get(A+"name") for n in x if n.tag.startswith("uses-permission")})
    exported=[(c.tag,c.get(A+"name"),c.get(A+"permission","")) for c in app if c.get(A+"exported")=="true"]
    return {"name":path.name,"versionName":x.get(A+"versionName"),"versionCode":x.get(A+"versionCode"),"sha256":hashlib.sha256(path.read_bytes()).hexdigest(),"permissions":perms,"exported":exported,"allowBackup":app.get(A+"allowBackup"),"rules":app.get(A+"dataExtractionRules")}
def extraction_gaps(path):
    x=ET.parse(path).getroot()
    return {channel:sorted(D-{n.get("domain") for n in x.findall(channel+"/exclude") if n.get("path")=="."}) for channel in ["cloud-backup","device-transfer"]}
def run(tree,merged,xml_override=None):
    source=tree/"app/src/main";m=manifest_info(source/"AndroidManifest.xml"); data={"manifest_source":m}
    fail=[]; review=[]; findings={}
    if merged: data["manifest_merged"]=manifest_info(merged)
    else: review.append("No final merged manifest supplied; dependencies and actual release variants not checked.")
    for label,v in list(data.items()):
        if "android.permission.INTERNET" in v["permissions"]:fail.append(label+": internet permission")
        if set(v["permissions"])-EXPECTED:review.append(label+": extra permissions: "+str(sorted(set(v["permissions"])-EXPECTED)))
        if v["allowBackup"]!="false" or not (v["rules"] or "").endswith("data_extraction_rules"):fail.append(label+": platform backup configuration")
        for kind,n,permission in v["exported"]:
            if n.split(".")[-1] in {"MainActivity"}:continue
            if permission in {"android.permission.START_VIEW_PERMISSION_USAGE","android.permission.DUMP","android.permission.BIND_JOB_SERVICE"}:continue
            review.append(label+": verify exported "+kind+" "+n+" ("+permission+")")
    gaps=extraction_gaps(xml_override or source/"res/xml/data_extraction_rules.xml");data["missing_backup_domains"]=gaps
    for k,missing in gaps.items():
        if missing: fail.append(k+": missing explicit excludes "+",".join(missing))
    src=source/"java/dev/rankedgym";kt={p.name:p.read_text("utf-8") for p in sorted(src.rglob("*.kt"))}
    if not kt:raise ValueError("App sources not found")
    # Review list, not a blanket claim of no telemetry or absence of runtime data.
    for k,rx in {"log_calls":r"(?:android\.util\.)?\bLog\.[vdiwe]\(","external_handoffs":r"Intent\.ACTION_(?:VIEW|SEND)|setPrimaryClip\(","provider_write":r"openOutputStream\(","network_stack":r"\b(?:OkHttpClient|HttpURLConnection|Retrofit|WebView|Socket)\s*\(|\.openConnection\s*\(","widget_mask":r"paintPrivateWidgets23\(","recents_and_screenshot":r"setRecentsScreenshotEnabled\(|FLAG_SECURE"}.items():
        # Surface names/locations only, never production payloads or exception content.
        findings[k]=[f"{name}:{i}" for name,body in kt.items() for i,line in enumerate(body.splitlines(),1) if re.search(rx,line)]
    if findings["network_stack"]:review.append("Network/client code detected: inspect manually.")
    for name,body in kt.items():
        for i,line in enumerate(body.splitlines(),1):
            if re.search(r"\bLog\.[dviwe]\(",line):
                if not re.search(r'\bLog\.[dviwe]\(\s*"[^"$]*"\s*,\s*"[^"$]*"\s*\)',line):
                    review.append(f"Inspect potentially nonliteral log at {name}:{i}.")
    preview=kt.get("ExchangePreview25.kt","")
    for label,token in [("clipboard sensitive flag","EXTRA_IS_SENSITIVE"),("clipboard explicit","setPrimaryClip("),("chooser","Intent.createChooser("),("share exact preview","putExtra(Intent.EXTRA_TEXT,text)")]:
        if token not in preview:review.append("Missing expected coach control: "+label)
    if "paintPrivateWidgets23(" not in kt.get("Water21Widgets.kt",""):review.append("Inspect water privacy gate")
    if not findings["recents_and_screenshot"]:review.append("A26 recent-apps/secure display gate not present in checked tree.")
    data.update(source_locations=findings,source_file_count=len(kt),failures=fail,review=review,scope="Static source/manifest only; no dynamic/device or OEM result.")
    return data
if __name__=="__main__":
    p=argparse.ArgumentParser();p.add_argument("--tree",required=True,type=Path);p.add_argument("--merged",type=Path);p.add_argument("--xml-override",type=Path);p.add_argument("--out",type=Path)
    a=p.parse_args();data=run(a.tree,a.merged,a.xml_override);txt=json.dumps(data,ensure_ascii=False,indent=2)
    if a.out:a.out.write_text(txt+"\n",encoding="utf-8")
    print(json.dumps({"failures":data["failures"],"review":data["review"],"scope":data["scope"]},ensure_ascii=False))
    raise SystemExit(int(bool(data["failures"])))
