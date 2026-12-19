param(
    [string]$Sdk = $env:ANDROID_HOME,
    [string]$Jdk = $env:JAVA_HOME,
    [switch]$Smoke
)
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
if (!$Sdk) { $Sdk = "$env:LOCALAPPDATA/Android/Sdk" }
if (!$Jdk) { $Jdk = 'C:/Program Files/Java/jdk-21' }
$tools = Get-ChildItem "$Sdk/build-tools" -Directory | Sort-Object Name -Descending | Select-Object -First 1
$bin = $tools.FullName
$jar = "$Sdk/platforms/android-34/android.jar"
if (!(Test-Path $jar)) { throw "Missing $jar" }
Push-Location $PSScriptRoot
try {
    $type = if ($Smoke) { 'smoke' } else { 'app' }
    $out = "build/$type"
    New-Item -Force -ItemType Directory -Path "$out/classes","$out/dex","$out/generated" | Out-Null
    $manifest = 'AndroidManifest.xml'
    $source = @(Get-ChildItem src -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName)
    if ($Smoke) {
        $manifest = "$out/AndroidManifest.xml"
        (Get-Content AndroidManifest.xml -Raw).Replace('</application>', '</application><instrumentation android:name=".AppCheck" android:targetPackage="cc.puff.kitten"/>') | Set-Content $manifest -Encoding utf8
        $source += 'test/AppCheck.java'
    }
    & "$bin/aapt2.exe" compile --dir res -o "$out/res.zip"
    & "$bin/aapt2.exe" link -o "$out/app.zip" --manifest $manifest -I $jar --java "$out/generated" -A assets "$out/res.zip"
    & "$Jdk/bin/javac.exe" -encoding UTF-8 --release 11 -classpath $jar -d "$out/classes" @source "$out/generated/cc/puff/kitten/R.java"
    & "$Jdk/bin/jar.exe" cf "$out/code.jar" -C "$out/classes" .
    & "$Jdk/bin/java.exe" -cp "$bin/lib/d8.jar" com.android.tools.r8.D8 --min-api 29 --lib $jar --output "$out/dex" "$out/code.jar"
    & "$Jdk/bin/jar.exe" uf "$out/app.zip" -C "$out/dex" classes.dex
    & "$bin/zipalign.exe" -f 4 "$out/app.zip" "$out/aligned.apk"
    $key = 'build/local.p12'
    $pass = 'build/local.pass'
    if (!(Test-Path $key)) {
        [Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(24)) | Set-Content $pass -Encoding ascii
        & "$Jdk/bin/keytool.exe" -genkeypair -keystore $key -storepass:file $pass -keyalg RSA -keysize 3072 -alias kitten -validity 10000 -dname 'CN=Kitten Local'
    }
    $apk = if ($Smoke) { "$out/smoke.apk" } else { 'Kitten.apk' }
    & "$Jdk/bin/java.exe" -jar "$bin/lib/apksigner.jar" sign --ks $key --ks-pass "file:$pass" --out $apk "$out/aligned.apk"
    & "$Jdk/bin/java.exe" -jar "$bin/lib/apksigner.jar" verify --verbose $apk
    Get-Item $apk | Select-Object FullName,Length
} finally { Pop-Location }
