$ErrorActionPreference = 'Stop'
$directory = Join-Path (Split-Path -Parent $PSScriptRoot) 'tessdata'
New-Item -ItemType Directory -Force -Path $directory | Out-Null

# Official tessdata_fast 4.1.0 models, licensed under Apache 2.0.
$models = @{
    eng = '7D4322BD2A7749724879683FC3912CB542F19906C83BCC1A52132556427170B2'
    rus = 'E16E5E036CCE1D9EC2B00063CF8B54472625B9E14D893A169E2B0DEDEB4DF225'
    jpn = '1F5DE9236D2E85F5FDF4B3C500F2D4926F8D9449F28F5394472D9E8D83B91B4D'
}

foreach ($lang in $models.Keys) {
    $file = Join-Path $directory "$lang.traineddata"
    if (-not (Test-Path -LiteralPath $file)) {
        $url = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/4.1.0/$lang.traineddata"
        $temp = Join-Path $directory ([System.IO.Path]::GetRandomFileName())
        try {
            Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile $temp
            if ((Get-FileHash -LiteralPath $temp -Algorithm SHA256).Hash -ne $models[$lang]) {
                throw "Invalid checksum for downloaded $lang model"
            }
            Move-Item -LiteralPath $temp -Destination $file
        } finally {
            if (Test-Path -LiteralPath $temp) { Remove-Item -LiteralPath $temp }
        }
    } elseif ((Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash -ne $models[$lang]) {
        throw "Unexpected model at $file. Existing file was kept."
    }
    Write-Host "Verified $lang"
}
