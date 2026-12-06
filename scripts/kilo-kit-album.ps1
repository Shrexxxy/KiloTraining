#Requires -Version 5.1
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$source = Join-Path $root 'app/build/screenshots/kilo-kit'
$album = Join-Path $root 'docs/kilo-kit'
$sections = [ordered]@{
    palette = @('Палитра', 'DiaryTheme.kt')
    typography = @('Типографика', 'DiaryTheme.kt')
    cards = @('Карточки', 'KiloKit.kt, Glass.kt')
    buttons = @('Кнопки', 'Glass.kt')
    fields = @('Поля', 'DiaryTextField.kt, ScannedProductPage.kt')
    chips = @('Чипы', 'DiaryFilterChip.kt')
    header = @('Шапка', 'ScreenHeader.kt')
    menu = @('Меню', 'KiloKit.kt')
    backgrounds = @('Фоны', 'Glass.kt, DiaryTheme.kt')
}
$themes = [ordered]@{ dark = 'Тёмная'; light = 'Светлая' }

foreach ($section in $sections.Keys) {
    foreach ($theme in $themes.Keys) {
        $name = "$section-$theme.png"
        if (-not (Test-Path -LiteralPath (Join-Path $source $name) -PathType Leaf)) {
            throw "Нет снимка $name. Запустите KiloKitGalleryTest."
        }
    }
}

[IO.Directory]::CreateDirectory($album) > $null
$blocks = foreach ($section in $sections.Keys) {
    $label, $files = $sections[$section]
    $figures = foreach ($theme in $themes.Keys) {
        $name = "$section-$theme.png"
        $caption = $themes[$theme]
        Copy-Item -LiteralPath (Join-Path $source $name) -Destination (Join-Path $album $name)
        @"
      <figure><figcaption>$caption</figcaption><img src="$name" alt="$label. $caption тема"></figure>
"@
    }
    @"
  <section>
    <h2>$label</h2>
    <p>Где в коде — <code>$files</code></p>
    <div class="screens">
$($figures -join "`n")
    </div>
  </section>
"@
}

$html = @"
<!doctype html>
<html lang="ru">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Витрина элементов KiloTraining</title>
  <style>
    * { box-sizing: border-box }
    body { font: 16px/1.5 system-ui, sans-serif; color: #242927; background: #f2f5f4; margin: 0 }
    main { max-width: 860px; padding: 32px 16px; margin: auto }
    h1 { font-size: clamp(24px, 5vw, 36px); margin: 0 0 32px }
    section { border-top: 1px solid #cdd7d2; padding: 20px 0 32px }
    h2 { margin: 0 }
    p { margin: 4px 0 16px }
    .screens { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px }
    figure { margin: 0 }
    figcaption { margin-bottom: 6px }
    img { display: block; width: 100%; height: auto; border-radius: 8px }
  </style>
</head>
<body>
<main>
  <h1>Витрина элементов KiloTraining</h1>
$($blocks -join "`n")
</main>
</body>
</html>
"@

$links = [regex]::Matches($html, '<img src="([^"]+)"')
if ($links.Count -ne ($sections.Count * $themes.Count)) {
    throw 'Число снимков в альбоме не совпадает с числом разделов и тем.'
}
foreach ($link in $links) {
    $name = $link.Groups[1].Value
    if (-not (Test-Path -LiteralPath (Join-Path $album $name) -PathType Leaf)) {
        throw "Битая ссылка на снимок $name."
    }
}

$index = Join-Path $album 'index.html'
[IO.File]::WriteAllText($index, $html + "`n", [Text.UTF8Encoding]::new($false))
Write-Output "Альбом обновлён. Снимков: $($links.Count). $index"
