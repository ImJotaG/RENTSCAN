<?php
// Muestra los últimos registros. Abrir con: ver.php?k=CLAVE
require __DIR__ . '/config.php';

if (!hash_equals(RENTSCAN_KEY, (string)($_GET['k'] ?? ''))) {
    sleep(2); // frena intentos de adivinar la clave
    http_response_code(401);
    exit('Falta la clave');
}
$files = glob(REGISTROS_DIR . '/*.txt') ?: [];
rsort($files);
$id = basename((string)($_GET['id'] ?? ''));
$k = urlencode(RENTSCAN_KEY);

// Texto plano de un registro (para copiar o para pasarlo al chat)
if ($id !== '' && is_file(REGISTROS_DIR . "/$id.txt")) {
    header('Content-Type: text/plain; charset=utf-8');
    readfile(REGISTROS_DIR . "/$id.txt");
    exit;
}
?><!DOCTYPE html>
<html lang="es">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Registros · RentScan</title>
<style>
  body { margin: 0; font: 15px/1.5 system-ui, sans-serif; color: #1b1f24; background: #fff; }
  main { max-width: 1000px; margin: 0 auto; padding: 24px; }
  h1 { font-size: 24px; margin: 0 0 4px; } h1 span { color: #f26b1d; }
  p.muted, .muted { color: #6b7280; }
  details { border: 1px solid #e6e8eb; border-radius: 12px; margin-bottom: 10px; animation: rise .3s ease both; }
  summary { cursor: pointer; padding: 14px 16px; display: flex; gap: 12px; align-items: center; }
  summary b { font-family: ui-monospace, Menlo, monospace; }
  summary a { margin-left: auto; color: #f26b1d; text-decoration: none; font-size: 14px; }
  pre { margin: 0; padding: 14px 16px; background: #f6f7f9; border-radius: 0 0 12px 12px; overflow: auto; font-size: 12px; max-height: 480px; }
  @keyframes rise { from { opacity: 0; transform: translateY(6px); } to { opacity: 1; transform: none; } }
</style>
</head>
<body>
<main>
<h1>Rent<span>Scan</span> · Registros</h1>
<p class="muted">Últimos registros enviados por la tablet. "Texto" abre el registro solo, para copiarlo.</p>
<?php foreach (array_slice($files, 0, 50) as $i => $f):
    $n = basename($f, '.txt');
    $first = strtok(file_get_contents($f, false, null, 0, 300), "\n"); ?>
  <details <?= $i === 0 ? 'open' : '' ?> style="animation-delay: <?= $i * 30 ?>ms">
    <summary>
      <b><?= htmlspecialchars(DateTime::createFromFormat('Ymd-His', substr($n, 0, 15))->format('d/m H:i:s')) ?></b>
      <span class="muted"><?= htmlspecialchars($first) ?></span>
      <a href="?k=<?= $k ?>&id=<?= urlencode($n) ?>">Texto</a>
    </summary>
    <pre><?= htmlspecialchars(file_get_contents($f)) ?></pre>
  </details>
<?php endforeach; if (!$files): ?>
  <p class="muted">Todavía no llegó ningún registro.</p>
<?php endif; ?>
</main>
</body>
</html>
