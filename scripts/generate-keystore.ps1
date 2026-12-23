# Sinh keystore PKCS12 tu-ky (self-signed) de ChatServer dung TLS khi demo.
# Mat khau keystore KHONG viet cung: doc tu bien moi truong HR_KEYSTORE_PASSWORD.
#
# Dung:
#   $env:HR_KEYSTORE_PASSWORD = "mat-khau-cua-ban"
#   powershell -File scripts/generate-keystore.ps1 [-KeystorePath keys/server.p12]
#
# Sau khi tao xong, chay server can dat them:
#   $env:HR_KEYSTORE_PATH = "keys/server.p12"
#   $env:HR_KEYSTORE_PASSWORD = "mat-khau-cua-ban"   (cung gia tri da dung o tren)

param(
    [string]$KeystorePath = "keys/server.p12",
    [string]$Alias = "hr-messenger"
)

$password = $env:HR_KEYSTORE_PASSWORD
if ([string]::IsNullOrEmpty($password)) {
    Write-Error "Thieu bien moi truong HR_KEYSTORE_PASSWORD"
    exit 1
}

$dir = Split-Path -Parent $KeystorePath
if ($dir -and -not (Test-Path $dir)) {
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
}

if (Test-Path $KeystorePath) {
    Remove-Item $KeystorePath -Force
}

keytool -genkeypair `
    -alias $Alias `
    -keyalg RSA -keysize 2048 -validity 365 `
    -keystore $KeystorePath -storetype PKCS12 `
    -storepass $password -keypass $password `
    -dname "CN=HR Messenger Demo, OU=HR, O=HR, L=HCM, S=HCM, C=VN"

if ($LASTEXITCODE -ne 0) {
    Write-Error "keytool loi, khong tao duoc keystore"
    exit $LASTEXITCODE
}

Write-Output "Da tao keystore tai $KeystorePath"
