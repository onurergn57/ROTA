$repo = 'onurergn57/ROTA'
$proje = $PSScriptRoot
Set-Location $proje
function Dur($m) { Write-Host $m -ForegroundColor Red; exit 1 }
function Kontrol($m) { if ($LASTEXITCODE -ne 0) { Dur $m } }

if (-not (Get-Command git -ErrorAction SilentlyContinue)) { Dur 'Git kurulu degil.' }
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { Dur 'GitHub CLI (gh) kurulu degil.' }
gh auth status; Kontrol 'GitHub girisi yok. Once: gh auth login'

$ver = [regex]::Match((Get-Content app\build.gradle -Raw), 'versionName "([^"]+)"').Groups[1].Value
$etiket = "v$ver"
$liste = gh release list --repo $repo --limit 100 --json tagName --jq '.[].tagName'; Kontrol 'GitHub deposuna ulasilamadi.'
if ($liste -contains $etiket) { Dur "$etiket zaten yayinda. Once yeni zip ile guncelle." }

$jdkler = @("$env:USERPROFILE\.jdks\*", "$env:USERPROFILE\.gradle\jdks\*", "$env:ProgramFiles\Android\Android Studio\jbr", "$env:ProgramFiles\Java\*")
$jdk = Get-Item $jdkler -ErrorAction SilentlyContinue | Where-Object {
  (Test-Path "$($_.FullName)\bin\java.exe") -and (Select-String "$($_.FullName)\release" -Pattern 'JAVA_VERSION="(17|21)' -Quiet -ErrorAction SilentlyContinue) } | Select-Object -First 1
if (-not $jdk) { Dur 'Java 17 veya 21 bulunamadi.' }
$env:JAVA_HOME = $jdk.FullName

$gradle = Get-ChildItem "$env:USERPROFILE\.gradle\wrapper\dists\gradle-8.9*\*\gradle-8.9\bin\gradle.bat" -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $gradle) { Dur 'Gradle 8.9 bulunamadi. Projeyi Android Studio ile bir kez derle.' }
$anahtar = Get-ChildItem ([Environment]::GetFolderPath('MyDocuments')) -Filter 'rota-anahtar*' -File | Select-Object -First 1
if (-not $anahtar) { Dur 'Belgeler klasorunde rota-anahtar dosyasi yok.' }
$imzaci = Get-ChildItem "$env:LOCALAPPDATA\Android\Sdk\build-tools\*\apksigner.bat" | Sort-Object FullName | Select-Object -Last 1
if (-not $imzaci) { Dur 'apksigner bulunamadi.' }

Write-Host "$etiket derleniyor..."
& $gradle.FullName assembleRelease; Kontrol 'Derleme basarisiz.'
$apk = Join-Path $proje 'app\build\ROTA.apk'
Write-Host 'Anahtar sifreni yaz ve Enter a bas:'
& $imzaci.FullName sign --ks $anahtar.FullName --ks-key-alias rota --out $apk app\build\outputs\apk\release\app-release-unsigned.apk
Kontrol 'Imzalama basarisiz. Sifreyi kontrol et.'

$gecici = Join-Path $env:TEMP "rota$(Get-Random)"
gh auth setup-git
gh repo clone $repo $gecici; Kontrol 'Depo indirilemedi.'
New-Item -ItemType Directory -Force "$gecici\app" | Out-Null
Copy-Item build.gradle, settings.gradle, .gitignore, yayinla.ps1, yayinla.cmd $gecici -Force
Copy-Item gradle $gecici -Recurse -Force
Copy-Item app\src "$gecici\app" -Recurse -Force
Copy-Item app\build.gradle "$gecici\app" -Force
git -C $gecici config user.name 'onurergn57'
git -C $gecici config user.email 'onurergn57@users.noreply.github.com'
git -C $gecici add -A
git -C $gecici diff --cached --quiet
if ($LASTEXITCODE -ne 0) {
  git -C $gecici commit -m "ROTA $ver"; Kontrol 'Kod kaydedilemedi.'
  git -C $gecici push; Kontrol 'Kod yuklenemedi.'
}
gh release create $etiket $apk --repo $repo --title "ROTA $ver" --notes-file NOTLAR.txt; Kontrol 'Yayinlanamadi.'
Write-Host "TAMAM: $etiket yayinda." -ForegroundColor Green
