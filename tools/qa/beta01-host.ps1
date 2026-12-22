[CmdletBinding()]
param([string]$Root=(Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path,[Parameter(Mandatory=$true)][string]$Out)
$ErrorActionPreference='Stop'
if(!(Test-Path -LiteralPath "$Root\gradlew.bat")){throw 'Use the actual candidate checkout.'}
if(Test-Path -LiteralPath $Out){throw 'Use a new evidence path; previous reports are immutable.'}
[void][IO.Directory]::CreateDirectory($Out);$Out=(Resolve-Path $Out).Path
if([string]::IsNullOrEmpty($env:JAVA_HOME)){throw 'JAVA_HOME must be set to the chosen verified JDK for both runs.'}
$jdkRelease=Join-Path $env:JAVA_HOME 'release';if(!(Test-Path $jdkRelease)){throw 'No JDK release file'}
$tools=@{};Select-String $jdkRelease -Pattern '^(JAVA_VERSION|IMPLEMENTOR|JAVA_RUNTIME_VERSION)='|% {$tools[$_.Line.Split('=')[0]]=$_.Line.Split('=')[1]}
$schemas=Join-Path $Root 'app\schemas\dev.rankedgym.GymDb'
function sha([string]$p){(Get-FileHash -LiteralPath $p -Algorithm SHA256).Hash.ToLowerInvariant()}
$inputs=@{};foreach($n in 'app/build.gradle.kts','domain/build.gradle.kts','build.gradle.kts','settings.gradle.kts','gradle/wrapper/gradle-wrapper.properties','gradle/wrapper/gradle-wrapper.jar','gradle.properties'){$inputs[$n]=sha(Join-Path $Root $n)}
$head=git -C $Root rev-parse HEAD;if($LASTEXITCODE -ne 0){throw 'git commit not available'}
$dirty=@(git -C $Root status --porcelain --untracked-files=no)
@{head=$head;trackedChanges=$dirty;inputs=$inputs;jdk=$tools;host=[Environment]::OSVersion.VersionString;device='NOT RUN';timestampUtc=[DateTime]::UtcNow.ToString('o')}|ConvertTo-Json -Depth 5|Set-Content "$Out\environment.json" -Encoding utf8
Push-Location $Root
try {
    $previous=$null
    foreach($i in 1,2) {
        $d="$Out\pass-$i";[void][IO.Directory]::CreateDirectory($d)
        & python "$PSScriptRoot\beta01_fixtures.py" --schemas $schemas --out "$d\fixtures" | Tee-Object "$d\fixtures.log"
        if($LASTEXITCODE -ne 0){throw "Fixture check failed (pass $i)."}
        & "$Root\gradlew.bat" --offline --console=plain --rerun-tasks --no-build-cache --max-workers=2 --project-cache-dir "$d\project-cache" :domain:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest | Tee-Object "$d\gradle.log"
        if($LASTEXITCODE -ne 0){throw "Gradle failed (pass $i)."}
        $records=@();foreach($folder in @('app/build/test-results/testDebugUnitTest','domain/build/test-results/test')){
            $files=@(Get-ChildItem -Path (Join-Path $Root $folder) -Filter 'TEST-*.xml' -File);if(!$files.Count){throw "Missing $folder results"}
            foreach($f in $files){[xml]$x=Get-Content -Raw -LiteralPath $f.FullName;foreach($case in $x.testsuite.testcase) {
                $records+=@{suite=[string]$case.classname;case=[string]$case.name;outcome=$(if($null -ne $case.failure){'FAIL'}elseif($null -ne $case.error){'ERROR'}elseif($null -ne $case.skipped){'SKIP'}else{'PASS'})}
            }}
        }
        $ordered=@($records|% {$_.suite+'::'+$_.case+'='+$_.outcome}|Sort-Object);$ordered|Set-Content "$d\tests.txt" -Encoding utf8
        if(!($ordered -match '=PASS$') -or ($ordered -match '=FAIL$|=ERROR$')){throw 'Tests failed or absent'}
        if($null -ne $previous -and (Compare-Object $previous $ordered)){throw 'Independent test identities/outcomes differ'}
        $previous=$ordered
        $lint=Get-Item (Join-Path $Root 'app/build/reports/lint-results-debug.xml');Copy-Item -LiteralPath $lint.FullName -Destination "$d\lint.xml"
        [xml]$l=Get-Content -Raw $lint.FullName
        $issues=@($l.issues.issue|Where-Object {$_ -and $_.severity -in 'Warning','Error','Fatal'}|% {[PSCustomObject]@{id=$_.id;severity=$_.severity;file=(($_.location|select -First 1).file);line=(($_.location|select -First 1).line);message=$_.message}})
        ConvertTo-Json -InputObject $issues -Depth 5|Set-Content "$d\lint-review.json" -Encoding utf8
        $apk=Get-Item (Join-Path $Root 'app/build/outputs/apk/debug/app-debug.apk')
        @{testcases=$ordered.Count;skipped=@($ordered -match '=SKIP$').Count;lintFindings=$issues.Count;apk_sha256=sha($apk.FullName);scope='host only; assess every Lint finding and skipped case manually'}|ConvertTo-Json|Set-Content "$d\summary.json" -Encoding utf8
    }
    Write-Output 'Two host test lists match. Not an Android, clean-install, permission, owner-path or fault-injection PASS.'
} finally {Pop-Location}
