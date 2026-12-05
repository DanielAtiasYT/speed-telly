param([Parameter(Mandatory,Position=0)][string]$Jar)
$ErrorActionPreference = 'Stop'
$fingerprint = '521A87AF6FAB8E4671747789CDC7A1A377B71534092C50FE4D00231A148040B4'
$certificatePath = Join-Path $PSScriptRoot 'DanielAtias.cer'
if ((Get-FileHash -LiteralPath $certificatePath -Algorithm SHA256).Hash -ne $fingerprint) { throw 'Unexpected release certificate.' }
$cert = [Security.Cryptography.X509Certificates.X509Certificate2]::new($certificatePath)
$publicKey = [Security.Cryptography.X509Certificates.RSACertificateExtensions]::GetRSAPublicKey($cert)
try {
    $digest = (Get-FileHash -LiteralPath $Jar -Algorithm SHA256).Hash
    foreach ($file in Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.json' -File) {
        $bytes = [IO.File]::ReadAllBytes($file.FullName)
        $signature = [IO.File]::ReadAllBytes([IO.Path]::ChangeExtension($file.FullName, 'sig'))
        if (!$publicKey.VerifyData($bytes, $signature, [Security.Cryptography.HashAlgorithmName]::SHA256, [Security.Cryptography.RSASignaturePadding]::Pkcs1)) {
            throw "Invalid signature on the release record $($file.Name)."
        }
        $record = [Text.Encoding]::UTF8.GetString($bytes) | ConvertFrom-Json
        if ($record.sha256 -eq $digest) {
            Write-Output "Verified DanielAtias release $($record.file)"
            return
        }
    }
    throw 'This file does not match any signed release in this kit.'
} finally {
    $publicKey.Dispose()
    $cert.Dispose()
}
