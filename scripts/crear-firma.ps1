# Crea la firma definitiva de Dezzy. La contraseña la escribes tú y no se muestra.
# Uso:  powershell -ExecutionPolicy Bypass -File scripts\crear-firma.ps1
$ErrorActionPreference = 'Stop'
$raiz = Split-Path $PSScriptRoot -Parent
$firma = Join-Path $raiz 'app\keystore\release.keystore'
$ajustes = Join-Path $raiz 'local.properties'
$keytool = 'C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe'

if (Test-Path $firma) { Write-Host 'Ya existe una firma. No la toco: si se cambia, nadie podria actualizar.' -ForegroundColor Yellow; exit 1 }
if (-not (Test-Path $keytool)) { Write-Host "No encuentro keytool en $keytool" -ForegroundColor Red; exit 1 }
if ((Test-Path $ajustes) -and (Select-String -Path $ajustes -Pattern '^(STORE_PASSWORD|KEY_ALIAS|KEY_PASSWORD)=' -Quiet)) {
    Write-Host 'local.properties ya tiene datos de una firma. No los toco.' -ForegroundColor Yellow; exit 1
}

function ConvertTo-Texto($s) {
    $p = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($s)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($p) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($p) }
}

Write-Host 'Inventa una contrasena de 16 o mas letras y numeros (sin espacios ni simbolos).'
Write-Host 'Guardala tambien en tu gestor de contrasenas: sin ella no podras publicar actualizaciones.'
$a = ConvertTo-Texto (Read-Host 'Contrasena' -AsSecureString)
$b = ConvertTo-Texto (Read-Host 'Escribela otra vez' -AsSecureString)
if ($a -cne $b) { Write-Host 'No coinciden. No se creo nada.' -ForegroundColor Red; exit 1 }
if ($a -cnotmatch '^[A-Za-z0-9]{16,}$') { Write-Host 'Debe tener 16 o mas letras y numeros, sin simbolos. No se creo nada.' -ForegroundColor Red; exit 1 }

New-Item -ItemType Directory -Force (Split-Path $firma) | Out-Null
$env:DEZZY_FIRMA = $a
try {
    & $keytool -genkeypair -keystore $firma -storetype PKCS12 -alias dezzy -keyalg RSA -keysize 4096 -validity 18250 -dname 'CN=Dezzy' -storepass:env DEZZY_FIRMA -keypass:env DEZZY_FIRMA
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path $firma)) { Write-Host 'No se pudo crear la firma.' -ForegroundColor Red; exit 1 }
} finally { Remove-Item Env:\DEZZY_FIRMA }

# local.properties nunca se sube a GitHub
[IO.File]::AppendAllText($ajustes, "`r`nSTORE_PASSWORD=$a`r`nKEY_ALIAS=dezzy`r`nKEY_PASSWORD=$a`r`n")

$copia = Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'Dezzy firma'
New-Item -ItemType Directory -Force $copia | Out-Null
if (-not (Test-Path (Join-Path $copia 'release.keystore'))) { Copy-Item $firma $copia }
Write-Host ''
Write-Host 'Firma creada.' -ForegroundColor Green
Write-Host "Copia en: $copia"
Write-Host 'Pasa esa copia a una USB o a otro lugar seguro. No se la mandes a nadie.'
