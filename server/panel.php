<?php
// Panel web de RentScan: autos escaneados, ficha de CarFlow, fotos de modelos y ajustes.
require __DIR__ . '/carflow.php';

session_name('rentscan_panel');
session_start();

function csrf(): string
{
    if (empty($_SESSION['csrf'])) $_SESSION['csrf'] = bin2hex(random_bytes(16));
    return $_SESSION['csrf'];
}

function csrf_ok(): bool
{
    return hash_equals(csrf(), (string)($_POST['csrf'] ?? ''));
}

function ir(string $q): void
{
    header('Location: panel.php' . $q);
    exit;
}

function flash(?string $m = null)
{
    if ($m !== null) { $_SESSION['flash'] = $m; return null; }
    $x = $_SESSION['flash'] ?? null;
    unset($_SESSION['flash']);
    return $x;
}

$aj = ajustes();
$p = $_GET['p'] ?? 'autos';

// ---------------------------------------------------------------- acceso
if (empty($aj['panel_hash'])) {
    // Primera vez: elegir contraseña del panel
    if ($_SERVER['REQUEST_METHOD'] === 'POST' && csrf_ok() && strlen((string)($_POST['pass'] ?? '')) >= 6) {
        $aj['panel_hash'] = password_hash((string)$_POST['pass'], PASSWORD_DEFAULT);
        guardar_ajustes($aj);
        $_SESSION['ok'] = true;
        ir('?p=ajustes');
    }
    pantalla_acceso('Elegí la contraseña del panel', 'Mínimo 6 caracteres. Se pide cada vez que entrás.', 'Guardar');
    exit;
}
if (empty($_SESSION['ok'])) {
    $error = '';
    if ($_SERVER['REQUEST_METHOD'] === 'POST' && csrf_ok()) {
        if (password_verify((string)($_POST['pass'] ?? ''), $aj['panel_hash'])) {
            session_regenerate_id(true);
            $_SESSION['ok'] = true;
            ir('');
        }
        sleep(2);
        $error = 'Contraseña incorrecta';
    }
    pantalla_acceso('Panel RentScan', 'Ingresá la contraseña del panel.', 'Entrar', $error);
    exit;
}
if ($_SERVER['REQUEST_METHOD'] === 'POST' && !csrf_ok()) { flash('La página venció, probá de nuevo.'); ir(''); }

// ---------------------------------------------------------------- acciones
if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    $do = $_POST['do'] ?? '';
    if ($do === 'consultar') {
        $vin = strtoupper(trim((string)$_POST['vin']));
        if (!vin_valido($vin)) { flash('El chasis tiene que tener 17 caracteres (sin I, O ni Q)'); ir(''); }
        $auto = carflow_para($vin, true);
        flash($auto['carflow_error'] ?? 'Ficha actualizada desde CarFlow');
        ir('?p=auto&vin=' . $vin);
    }
    if ($do === 'ajustes') {
        foreach (['carflow_user', 'web_user'] as $k) $aj[$k] = trim((string)$_POST[$k]);
        foreach (['carflow_pass', 'web_pass'] as $k) if (($_POST[$k] ?? '') !== '') $aj[$k] = (string)$_POST[$k];
        if (strlen((string)($_POST['panel_pass'] ?? '')) >= 6) $aj['panel_hash'] = password_hash((string)$_POST['panel_pass'], PASSWORD_DEFAULT);
        guardar_ajustes($aj);
        flash('Ajustes guardados');
        ir('?p=ajustes');
    }
    if ($do === 'foto') {
        $modelo = trim((string)$_POST['modelo']);
        $f = $_FILES['foto'] ?? null;
        if ($modelo === '' || !$f || $f['error'] !== UPLOAD_ERR_OK) { flash('Elegí una foto (error ' . ($f['error'] ?? '-') . ')'); ir('?p=modelos'); }
        $ok = guardar_foto($f['tmp_name'], modelo_slug($modelo));
        flash($ok ? "Foto guardada para $modelo" : 'No se pudo leer la imagen (usar JPG o PNG)');
        ir('?p=modelos');
    }
    if ($do === 'logo') {
        $marca = trim((string)$_POST['marca']);
        $f = $_FILES['logo'] ?? null;
        if ($marca === '' || !$f || $f['error'] !== UPLOAD_ERR_OK) { flash('Elegí la marca y el logo'); ir('?p=marcas'); }
        $ok = guardar_logo($f['tmp_name'], modelo_slug($marca));
        flash($ok ? "Logo guardado para $marca" : 'No se pudo leer la imagen (mejor PNG con fondo transparente)');
        ir('?p=marcas');
    }
    // Importar flota: el navegador lee el Excel y manda solo las columnas necesarias, de a tandas
    if ($do === 'importar') {
        header('Content-Type: application/json; charset=utf-8');
        $filas = json_decode((string)($_POST['filas'] ?? ''), true);
        if (!is_array($filas)) exit('{"ok":false}');
        $n = 0;
        foreach ($filas as $f) if (importar_auto((array)$f)) $n++;
        exit(json_encode(['ok' => true, 'n' => $n]));
    }
    // Carga en lote: el navegador ya convirtió cada imagen (PNG para logos, JPG para fotos)
    if ($do === 'logo_lote' || $do === 'foto_lote') {
        header('Content-Type: application/json; charset=utf-8');
        $nombre = trim((string)($_POST['nombre'] ?? ''));
        $f = $_FILES['archivo'] ?? null;
        if ($nombre === '' || !$f || $f['error'] !== UPLOAD_ERR_OK) exit(json_encode(['ok' => false, 'msg' => 'No llegó el archivo']));
        if ($do === 'logo_lote') {
            $slug = modelo_slug($nombre);
            $ok = guardar_logo($f['tmp_name'], $slug);
            exit(json_encode(['ok' => $ok, 'msg' => $ok ? 'Logo de ' . strtoupper(str_replace('-', ' ', $slug)) : 'Imagen inválida'], JSON_UNESCAPED_UNICODE));
        }
        [$exactos, $parciales] = buscar_modelos($nombre);
        // El exacto siempre se reemplaza; las otras versiones solo si todavía no tienen foto
        $parciales = array_values(array_filter($parciales, fn($m) => !is_file(FOTOS_DIR . '/' . modelo_slug($m) . '.jpg')));
        $modelos = array_merge($exactos, $parciales);
        if (!$exactos && !$parciales && !buscar_modelos($nombre)[2]) exit(json_encode(['ok' => false, 'msg' => 'No coincide con ningún modelo'], JSON_UNESCAPED_UNICODE));
        if (!$modelos) exit(json_encode(['ok' => true, 'msg' => 'Todas sus versiones ya tenían foto (no se cambió nada)'], JSON_UNESCAPED_UNICODE));
        if (!is_dir(FOTOS_DIR)) mkdir(FOTOS_DIR, 0750, true);
        $tmp = FOTOS_DIR . '/_lote.jpg';
        $ok = guardar_foto($f['tmp_name'], '_lote');
        if ($ok) foreach ($modelos as $m) copy($tmp, FOTOS_DIR . '/' . modelo_slug($m) . '.jpg');
        @unlink($tmp);
        $msg = count($modelos) === 1 ? "Foto de {$modelos[0]}" : 'Foto de ' . count($modelos) . ' modelos: ' . implode(', ', array_slice($modelos, 0, 6)) . (count($modelos) > 6 ? '…' : '');
        exit(json_encode(['ok' => $ok, 'msg' => $ok ? $msg : 'Imagen inválida'], JSON_UNESCAPED_UNICODE));
    }
    if ($do === 'borrar_foto') {
        @unlink(FOTOS_DIR . '/' . modelo_slug((string)$_POST['modelo']) . '.jpg');
        flash('Foto borrada');
        ir('?p=modelos');
    }
    if ($do === 'vincular') {
        $file = AUTOS_DIR . '/' . basename((string)$_POST['archivo']);
        $i = (int)$_POST['i'];
        $dest = trim((string)$_POST['auto']);
        $vin = vin_valido(strtoupper($dest)) ? strtoupper($dest) : vin_por_matricula($dest);
        $origen = leer_json($file, ['escaneos' => []]);
        if (!$vin) { flash("No encontré un auto con matrícula o chasis \"$dest\""); ir('?p=sinvin'); }
        if (!isset($origen['escaneos'][$i])) { flash('Ese escaneo ya no está'); ir('?p=sinvin'); }
        $scan = $origen['escaneos'][$i];
        array_splice($origen['escaneos'], $i, 1);
        if ($origen['escaneos']) guardar_json($file, $origen); else @unlink($file);
        $a = leer_auto($vin);
        $a['escaneos'][] = $scan;
        usort($a['escaneos'], fn($x, $y) => strcmp($y['fecha'], $x['fecha']));
        $a['ultimo'] = max($a['ultimo'] ?? '', $scan['fecha']);
        guardar_auto($a);
        flash('Escaneo vinculado a ' . modelo_de($a) . ' ' . ($a['carflow']['matricula'] ?? $vin));
        ir('?p=sinvin');
    }
    if ($do === 'borrar_sinvin') {
        $file = AUTOS_DIR . '/' . basename((string)$_POST['archivo']);
        $origen = leer_json($file, ['escaneos' => []]);
        array_splice($origen['escaneos'], (int)$_POST['i'], 1);
        if ($origen['escaneos']) guardar_json($file, $origen); else @unlink($file);
        flash('Escaneo borrado');
        ir('?p=sinvin');
    }
    if ($do === 'launcher') {
        $c = launcher_config();
        $pin = preg_replace('/\D/', '', (string)($_POST['pin'] ?? ''));
        if (strlen($pin) >= 4) $c['pin'] = substr($pin, 0, 8);
        $tiles = [];
        foreach ((array)($_POST['t'] ?? []) as $i => $t) {
            if (trim((string)($t['titulo'] ?? '')) === '' || !empty($t['quitar'])) continue;
            $tiles[] = [
                'id' => modelo_slug((string)($t['id'] ?? '') ?: (string)$t['titulo']) ?: 'boton' . $i,
                'titulo' => substr(trim((string)$t['titulo']), 0, 30),
                'subtitulo' => substr(trim((string)($t['subtitulo'] ?? '')), 0, 60),
                'tipo' => in_array($t['tipo'] ?? '', ['app', 'web', 'camara'], true) ? $t['tipo'] : 'web',
                'destino' => substr(trim((string)($t['destino'] ?? '')), 0, 300),
                'video' => basename((string)($t['video'] ?? '')),
                'foto' => basename((string)($t['foto'] ?? '')),
            ];
        }
        $c['tiles'] = $tiles;
        guardar_json(LAUNCHER_FILE, $c);
        flash('Launcher guardado. La tablet lo toma al volver al inicio.');
        ir('?p=launcher');
    }
    // Video de un botón, subido en partes de 1 MB (así no choca con el límite de subida del hosting)
    if ($do === 'video_parte') {
        header('Content-Type: application/json');
        $id = modelo_slug((string)$_POST['id']);
        $n = (int)$_POST['n']; $total = (int)$_POST['total'];
        $esFoto = ($_POST['cual'] ?? '') === 'foto';
        $ext = $esFoto ? 'jpg' : (strtolower((string)$_POST['ext']) === 'webm' ? 'webm' : 'mp4');
        if ($id === '' || $total < 1 || $total > 300) exit('{"ok":false}');
        if (!is_dir(VIDEOS_DIR)) mkdir(VIDEOS_DIR, 0750, true);
        $tmp = VIDEOS_DIR . "/_subiendo-$id";
        file_put_contents($tmp, file_get_contents($_FILES['parte']['tmp_name']), $n === 0 ? 0 : FILE_APPEND);
        if ($n < $total - 1) exit('{"ok":true}');
        $name = $id . ($esFoto ? '-foto-' : '-') . date('YmdHis') . '.' . $ext;
        rename($tmp, VIDEOS_DIR . '/' . $name);
        $campo = $esFoto ? 'foto' : 'video';
        $c = launcher_config();
        foreach ($c['tiles'] as &$t) {
            if ($t['id'] === $id) {
                if (!empty($t[$campo])) @unlink(VIDEOS_DIR . '/' . basename($t[$campo]));
                $t[$campo] = $name;
            }
        }
        unset($t);
        guardar_json(LAUNCHER_FILE, $c);
        exit(json_encode(['ok' => true, 'video' => $name]));
    }
    if ($do === 'salir') { session_destroy(); ir(''); }
}

/** Guarda la foto como JPG de hasta 1400 px de ancho. */
function guardar_foto(string $tmp, string $slug): bool
{
    if (!is_dir(FOTOS_DIR)) mkdir(FOTOS_DIR, 0750, true);
    $dest = FOTOS_DIR . "/$slug.jpg";
    $info = @getimagesize($tmp);
    if (!$info) return false;
    if (!function_exists('imagecreatefromstring')) {
        return $info[2] === IMAGETYPE_JPEG && move_uploaded_file($tmp, $dest);
    }
    $img = @imagecreatefromstring((string)file_get_contents($tmp));
    if (!$img) return false;
    $w = imagesx($img); $h = imagesy($img);
    if ($w > 1400) {
        $nh = (int)round($h * 1400 / $w);
        $r = imagecreatetruecolor(1400, $nh);
        imagefill($r, 0, 0, imagecolorallocate($r, 255, 255, 255));
        imagecopyresampled($r, $img, 0, 0, 0, 0, 1400, $nh, $w, $h);
        $img = $r;
    } else {
        // fondo blanco para PNG con transparencia
        $r = imagecreatetruecolor($w, $h);
        imagefill($r, 0, 0, imagecolorallocate($r, 255, 255, 255));
        imagecopy($r, $img, 0, 0, 0, 0, $w, $h);
        $img = $r;
    }
    return imagejpeg($img, $dest, 85);
}

/**
 * Modelos que corresponden a un nombre de archivo: [exactos, versiones que lo contienen, hubo alguno].
 * Ej "onix" -> exacto CHEVROLET ONIX y versiones ONIX 1.2 LT, ONIX HB 1.0 LS…
 */
function buscar_modelos(string $nombre): array
{
    $q = modelo_slug($nombre);
    if ($q === '') return [[], [], false];
    $exacto = []; $parcial = [];
    foreach (todos_los_autos() as $a) {
        $m = modelo_de($a);
        $cf = $a['carflow'] ?? [];
        $cands = array_filter([modelo_slug($m), modelo_slug($cf['modelo'] ?? ''), modelo_slug($cf['version'] ?? '')]);
        foreach ($cands as $c) {
            if ($c === $q) $exacto[$m] = true;
            elseif (strpos('-' . $c . '-', '-' . $q . '-') !== false || strpos($c, $q) === 0) $parcial[$m] = true;
        }
    }
    $par = array_keys(array_diff_key($parcial, $exacto));
    sort($par);
    return [array_keys($exacto), $par, (bool)($exacto || $parcial)];
}

/** Crea o actualiza un auto con los datos del listado de flota (no pisa una consulta de CarFlow reciente). */
function importar_auto(array $f): bool
{
    $vin = strtoupper(preg_replace('/\s+/', '', (string)($f['chasis'] ?? '')));
    if (!vin_valido($vin)) return false;
    $t = fn($k) => trim((string)($f[$k] ?? ''));
    $a = leer_auto($vin);
    if (!empty($a['carflow_ts']) && time() - $a['carflow_ts'] < 12 * 3600) return true;
    $contrato = $t('contrato');
    $afe = preg_match('/^(\d+)\s*(.*)$/', $contrato, $m) ? $m[1] : '';
    $cliente = trim($afe !== '' ? $m[2] : $contrato, " .-\t");
    $fecha = fn($s) => preg_match('/^\d\d\/\d\d\/\d\d/', $s) ? $s : '';
    $a['carflow'] = array_merge($a['carflow'] ?? [], [
        'codigo' => preg_replace('/\.0$/', '', $t('codigo')),
        'matricula' => $t('matricula'), 'marca' => strtoupper($t('marca')), 'modelo' => $t('modelo'),
        'version' => $t('version'), 'anio' => preg_replace('/\.0$/', '', $t('anio')), 'color' => $t('color'),
        'combustible' => $t('combustible_tipo'), 'km' => (int)round((float)$t('km')),
        'oficina' => $t('oficina'), 'estado' => $t('estado'), 'motor' => $t('motor'),
        'padron' => preg_replace('/\.0$/', '', $t('padron')), 'empresa' => $t('flota'),
        'aseguradora' => $t('aseguradora'), 'cobertura' => $t('cobertura'), 'poliza' => preg_replace('/\.0$/', '', $t('poliza')),
        'poliza_vence' => $fecha($t('poliza_vence')),
        'cliente' => $cliente, 'afectacion' => $afe,
        'consultado' => 'listado de flota ' . date('d/m/Y'),
    ]);
    $a['importado'] = date('Y-m-d H:i:s');
    guardar_auto($a);
    return true;
}

/** Guarda el logo como PNG (mantiene la transparencia), hasta 512 px. */
function guardar_logo(string $tmp, string $slug): bool
{
    if ($slug === '') return false;
    if (!is_dir(LOGOS_DIR)) mkdir(LOGOS_DIR, 0750, true);
    $dest = LOGOS_DIR . "/$slug.png";
    $info = @getimagesize($tmp);
    if (!$info) return false;
    if (!function_exists('imagecreatefromstring')) {
        return $info[2] === IMAGETYPE_PNG && move_uploaded_file($tmp, $dest);
    }
    $img = @imagecreatefromstring((string)file_get_contents($tmp));
    if (!$img) return false;
    $w = imagesx($img); $h = imagesy($img);
    $k = min(1, 512 / max($w, $h));
    $nw = max(1, (int)round($w * $k)); $nh = max(1, (int)round($h * $k));
    $r = imagecreatetruecolor($nw, $nh);
    imagealphablending($r, false);
    imagesavealpha($r, true);
    imagefill($r, 0, 0, imagecolorallocatealpha($r, 255, 255, 255, 127));
    imagecopyresampled($r, $img, 0, 0, 0, 0, $nw, $nh, $w, $h);
    return imagepng($r, $dest, 6);
}

/** Todos los autos guardados, el último escaneado primero. */
function todos_los_autos(): array
{
    $out = [];
    foreach (glob(AUTOS_DIR . '/*.json') ?: [] as $f) {
        if (strpos(basename($f), 'SIN-VIN-') === 0) continue;
        $out[] = leer_json($f);
    }
    // primero los escaneados (el más reciente arriba), después el resto por modelo
    usort($out, fn($a, $b) => [$b['ultimo'] ?? '', modelo_de($a)] <=> [$a['ultimo'] ?? '', modelo_de($b)]);
    return $out;
}

function fecha_corta(?string $f): string
{
    if (!$f) return '—';
    $t = strtotime($f);
    return $t ? date('d/m H:i', $t) : $f;
}

// ---------------------------------------------------------------- vistas
function cabeza(string $titulo, string $activo): void
{
    $sinvin = 0;
    foreach (archivos_sin_vin() as $f) $sinvin += count(leer_json($f)['escaneos'] ?? []);
    $nav = ['autos' => 'Autos', 'sinvin' => 'Sin vincular' . ($sinvin ? " ($sinvin)" : ''), 'modelos' => 'Modelos', 'marcas' => 'Marcas', 'importar' => 'Importar flota', 'launcher' => 'Launcher', 'ajustes' => 'Ajustes'];
    ?><!DOCTYPE html>
<html lang="es"><head>
<meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title><?= e($titulo) ?> · RentScan</title>
<style><?= estilos() ?></style>
</head><body>
<header class="top">
  <a class="brand" href="panel.php"><span class="ring"></span>Rent<b>Scan</b></a>
  <nav><?php foreach ($nav as $k => $v): ?><a class="<?= $k === $activo ? 'on' : '' ?>" href="?p=<?= $k ?>"><?= $v ?></a><?php endforeach; ?></nav>
  <form method="post"><input type="hidden" name="csrf" value="<?= csrf() ?>"><button class="link" name="do" value="salir">Salir</button></form>
</header>
<main>
<?php if ($f = flash()): ?><div class="flash"><?= e($f) ?></div><?php endif;
}

function pie(): void
{
    echo "</main></body></html>";
}

function pantalla_acceso(string $titulo, string $sub, string $boton, string $error = ''): void
{
    ?><!DOCTYPE html>
<html lang="es"><head>
<meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>RentScan</title><style><?= estilos() ?></style></head>
<body class="login">
<form method="post" class="card login-card">
  <div class="brand big"><span class="ring spin"></span>Rent<b>Scan</b></div>
  <h2><?= e($titulo) ?></h2><p class="muted"><?= e($sub) ?></p>
  <input type="hidden" name="csrf" value="<?= csrf() ?>">
  <input type="password" name="pass" autofocus required minlength="6" placeholder="Contraseña">
  <?php if ($error): ?><p class="err"><?= e($error) ?></p><?php endif; ?>
  <button><?= e($boton) ?></button>
</form></body></html><?php
}

/** Bloque para subir muchas imágenes juntas; el navegador las convierte antes de subirlas. */
function carga_lote(string $accion, string $boton, string $ayuda): string
{
    $csrf = csrf();
    $esLogo = $accion === 'logo_lote' ? 'true' : 'false';
    return <<<HTML
<div class="card lote">
  <label class="file"><input type="file" multiple accept="image/*,.svg" onchange="subirLote(this, '$accion', $esLogo)"><span>$boton</span></label>
  <span class="muted small">$ayuda</span>
  <ul class="res"></ul>
</div>
<script>
async function convertir(file, esLogo) {
  const url = URL.createObjectURL(file);
  const img = new Image();
  await new Promise((ok, mal) => { img.onload = ok; img.onerror = mal; img.src = url; });
  let w = img.naturalWidth || 512, h = img.naturalHeight || 512;
  const max = esLogo ? 512 : 1400;
  // los SVG se dibujan nítidos a cualquier tamaño: llevarlos al máximo
  const esSvg = /\.svg$/i.test(file.name) || file.type === 'image/svg+xml';
  const k = esSvg ? max / Math.max(w, h) : Math.min(1, max / Math.max(w, h));
  w = Math.round(w * k); h = Math.round(h * k);
  const c = document.createElement('canvas'); c.width = w; c.height = h;
  const g = c.getContext('2d');
  if (!esLogo) { g.fillStyle = '#fff'; g.fillRect(0, 0, w, h); }
  g.drawImage(img, 0, 0, w, h);
  URL.revokeObjectURL(url);
  return await new Promise(r => c.toBlob(r, esLogo ? 'image/png' : 'image/jpeg', 0.88));
}
async function subirLote(input, accion, esLogo) {
  const ul = input.closest('.lote').querySelector('.res');
  ul.innerHTML = '';
  for (const file of input.files) {
    const li = document.createElement('li');
    const nombre = file.name.replace(/\.[^.]+$/, '');
    li.innerHTML = '<b></b> <span class="muted">subiendo…</span>';
    li.querySelector('b').textContent = file.name;
    ul.appendChild(li);
    try {
      const blob = await convertir(file, esLogo);
      const fd = new FormData();
      fd.append('csrf', '$csrf'); fd.append('do', accion); fd.append('nombre', nombre);
      fd.append('archivo', blob, nombre + (esLogo ? '.png' : '.jpg'));
      const r = await (await fetch('panel.php', { method: 'POST', body: fd })).json();
      li.className = r.ok ? 'ok' : 'bad';
      li.querySelector('span').textContent = r.msg;
    } catch (e) {
      li.className = 'bad';
      li.querySelector('span').textContent = 'No se pudo leer la imagen';
    }
  }
  const btn = document.createElement('a'); btn.href = location.href; btn.textContent = 'Ver resultado'; btn.className = 'ver';
  ul.appendChild(btn);
}
</script>
HTML;
}

function silueta(): string
{
    return '<svg viewBox="0 0 200 90" class="sil"><path d="M8 70V52q2-9 30-11l26-3q18-24 44-25h30q20 4 32 25 22 4 22 18v14z" fill="#ffe3d1" stroke="#f26b1d" stroke-width="2"/><circle cx="48" cy="70" r="13" fill="#1b1f24"/><circle cx="48" cy="70" r="6" fill="#d1d5db"/><circle cx="158" cy="70" r="13" fill="#1b1f24"/><circle cx="158" cy="70" r="6" fill="#d1d5db"/></svg>';
}

function tarjeta_foto(array $a): string
{
    $slug = foto_de($a);
    return $slug ? '<img src="foto.php?m=' . e($slug) . '" alt="">' : silueta();
}

// ---------- autos
if ($p === 'autos') {
    $q = strtoupper(trim((string)($_GET['q'] ?? '')));
    $autos = array_filter(todos_los_autos(), function ($a) use ($q) {
        if ($q === '') return true;
        return (strpos($a['vin'], $q) !== false) || (strpos(strtoupper($a['carflow']['matricula'] ?? ''), $q) !== false)
            || (strpos(strtoupper(modelo_de($a)), $q) !== false);
    });
    $total = count($autos);
    $autos = array_slice($autos, 0, 120);
    cabeza('Autos', 'autos');
    ?>
    <div class="row">
      <form class="search"><input name="q" value="<?= e($q) ?>" placeholder="Buscar por matrícula, chasis o modelo"><button>Buscar</button></form>
      <form method="post" class="search"><input type="hidden" name="csrf" value="<?= csrf() ?>">
        <input name="vin" placeholder="Consultar un chasis en CarFlow" maxlength="17" style="text-transform:uppercase">
        <button name="do" value="consultar" class="ghost">Consultar</button></form>
    </div>
    <div class="grid">
    <?php $i = 0; foreach ($autos as $a):
        $cf = $a['carflow'] ?? null; $u = $a['escaneos'][0] ?? null; $n = $u ? count($u['fallas']) : null; ?>
      <a class="car" href="?p=auto&vin=<?= e($a['vin']) ?>" style="--i:<?= $i++ ?>">
        <div class="pic"><?= tarjeta_foto($a) ?></div>
        <div class="info">
          <b><?php if ($lg = logo_de(marca_de($a))): ?><img class="mini" src="foto.php?l=<?= e($lg) ?>" alt=""><?php endif; ?><?= e(modelo_de($a)) ?></b>
          <span class="plate"><?= e($cf['matricula'] ?? 'Sin matrícula') ?></span>
          <span class="muted mono"><?= e($a['vin']) ?></span>
          <div class="chips">
            <?php if ($n !== null): ?><span class="pill <?= $n ? 'bad' : 'ok' ?>"><?= $n ? "$n fallas" : 'Sin fallas' ?></span><?php endif; ?>
            <?php if ($u && $u['check']): ?><span class="pill bad">Check</span><?php endif; ?>
            <?php if (!empty($cf['estado'])): ?><span class="pill <?= stripos($cf['estado'], 'alquil') !== false ? 'rent' : '' ?>"><?= e($cf['estado']) ?></span><?php endif; ?>
            <?php if (!empty($cf['cliente'])): ?><span class="small"><?= e($cf['cliente']) ?></span><?php endif; ?>
            <?php if (!empty($a['ultimo'])): ?><span class="muted small">Escaneado <?= e(fecha_corta($a['ultimo'])) ?></span><?php endif; ?>
          </div>
        </div>
      </a>
    <?php endforeach; ?>
    </div>
    <?php if ($total > count($autos)): ?><p class="muted">Mostrando <?= count($autos) ?> de <?= $total ?>. Usá el buscador para encontrar el resto.</p><?php endif; ?>
    <?php if (!$autos): ?><p class="muted">Todavía no hay autos. Aparecen cuando la tablet analiza uno o cuando consultás un chasis.</p><?php endif;
    pie();
    exit;
}

// ---------- ficha de un auto
if ($p === 'auto') {
    $vin = strtoupper((string)($_GET['vin'] ?? ''));
    $a = leer_auto($vin);
    $cf = $a['carflow'] ?? null;
    cabeza(modelo_de($a), 'autos');
    ?>
    <div class="hero">
      <div class="pic big"><?= tarjeta_foto($a) ?></div>
      <div>
        <h1><?= e(modelo_de($a)) ?></h1>
        <div class="plate big"><?= e($cf['matricula'] ?? 'Sin matrícula') ?></div>
        <p class="mono muted"><?= e($vin) ?></p>
        <form method="post"><input type="hidden" name="csrf" value="<?= csrf() ?>"><input type="hidden" name="vin" value="<?= e($vin) ?>">
          <button name="do" value="consultar">Actualizar desde CarFlow</button></form>
        <?php if (!empty($a['carflow_error'])): ?>
          <p class="err"><?= e($a['carflow_error']) ?></p>
          <?php if (!empty($a['carflow_pasos'])): ?><p class="small muted">Pasos: <?php foreach ($a['carflow_pasos'] as $k => $v) echo e("$k: $v") . '<br>'; ?></p><?php endif; ?>
        <?php endif; ?>
      </div>
    </div>
    <?php if ($cf):
        $filas = [
            'Marca' => $cf['marca'], 'Modelo' => $cf['version'] ?: $cf['modelo'], 'Año' => $cf['anio'], 'Color' => $cf['color'],
            'Combustible' => $cf['combustible'], 'Caja' => $cf['caja'], 'Tracción' => $cf['traccion'],
            'Estado' => $cf['estado'], 'Cliente' => $cf['cliente'] ?? '', 'Afectación (contrato)' => $cf['afectacion'] ?? '',
            'Salida prevista' => $cf['salida_prevista'] ?? '', 'Devolución prevista' => $cf['entrada_prevista'] ?? '',
            'Km (CarFlow)' => number_format((float)$cf['km'], 0, ',', '.'), 'Oficina' => $cf['oficina'],
            'Motor' => $cf['motor'], 'Padrón' => $cf['padron'] . ' ' . $cf['intendencia'], 'Empresa' => $cf['empresa'],
            'Seguro' => trim($cf['aseguradora'] . ' · ' . $cf['cobertura'], ' ·'), 'Póliza' => trim($cf['poliza'] . ($cf['poliza_vence'] ? ' · vence ' . $cf['poliza_vence'] : '')),
            'GPS' => $cf['gps'], 'Observaciones' => $cf['observaciones'],
        ]; ?>
      <h2>Ficha CarFlow <span class="muted small">consultada <?= e($cf['consultado']) ?></span></h2>
      <div class="kv">
        <?php $i = 0; foreach ($filas as $k => $v): if (trim((string)$v) === '') continue; ?>
          <div style="--i:<?= $i++ ?>"><span><?= e($k) ?></span><b><?= e($v) ?></b></div>
        <?php endforeach; ?>
      </div>
    <?php endif; ?>

    <h2>Escaneos (<?= count($a['escaneos']) ?>)</h2>
    <?php foreach ($a['escaneos'] as $i => $s): ?>
      <details class="scan" <?= $i === 0 ? 'open' : '' ?> style="--i:<?= $i ?>">
        <summary>
          <b><?= e(fecha_corta($s['fecha'])) ?></b>
          <span class="pill <?= $s['fallas'] ? 'bad' : 'ok' ?>"><?= $s['fallas'] ? count($s['fallas']) . ' fallas' : 'Sin fallas' ?></span>
          <?php if ($s['check'] !== null): ?><span class="pill <?= $s['check'] ? 'bad' : 'ok' ?>">Check <?= $s['check'] ? 'encendido' : 'apagado' ?></span><?php endif; ?>
          <span class="muted small"><?= e(trim($s['accion'] . ' · ' . $s['bateria'] . ' · ' . $s['equipo'], ' ·')) ?></span>
        </summary>
        <?php foreach ($s['fallas'] as $f): ?>
          <div class="dtc"><b class="mono"><?= e($f['codigo']) ?></b><span><?= e($f['descripcion'] ?: 'Sin descripción') ?></span><span class="muted small"><?= e($f['tipo']) ?></span></div>
        <?php endforeach; ?>
        <?php if ($s['vivo']): ?>
          <div class="live"><?php foreach ($s['vivo'] as $k => $v): ?><div><span><?= e($k) ?></span><b><?= e($v) ?></b></div><?php endforeach; ?></div>
        <?php endif; ?>
      </details>
    <?php endforeach; ?>
    <?php if (!$a['escaneos']): ?><p class="muted">Todavía no se escaneó con la tablet.</p><?php endif;
    pie();
    exit;
}

// ---------- modelos y fotos
if ($p === 'modelos') {
    $modelos = [];
    foreach (todos_los_autos() as $a) {
        $m = modelo_de($a);
        $modelos[$m] = ($modelos[$m] ?? 0) + 1;
    }
    ksort($modelos);
    cabeza('Modelos', 'modelos');
    ?>
    <p class="muted">La foto de cada modelo aparece en la tablet y en el panel. Conviene una foto del auto de costado, con fondo claro.</p>
    <?= carga_lote('foto_lote', 'Subir varias fotos', 'El nombre del archivo es el modelo. Con el nombre completo va a ese modelo (renault-kwid-zen.jpg); con una parte va a todas sus versiones (kwid.jpg = todos los Kwid).') ?>
    <div class="grid">
    <?php $i = 0; foreach ($modelos as $m => $n): $slug = modelo_slug($m); $tiene = is_file(FOTOS_DIR . "/$slug.jpg"); ?>
      <form method="post" enctype="multipart/form-data" class="car model" style="--i:<?= $i++ ?>">
        <input type="hidden" name="csrf" value="<?= csrf() ?>"><input type="hidden" name="modelo" value="<?= e($m) ?>">
        <div class="pic"><?= $tiene ? '<img src="foto.php?m=' . e($slug) . '&t=' . filemtime(FOTOS_DIR . "/$slug.jpg") . '" alt="">' : silueta() ?></div>
        <div class="info">
          <b><?= e($m) ?></b><span class="muted small"><?= $n ?> auto<?= $n > 1 ? 's' : '' ?></span>
          <label class="file"><input type="file" name="foto" accept="image/*" onchange="this.form.submit()"><span><?= $tiene ? 'Cambiar foto' : 'Subir foto' ?></span></label>
          <input type="hidden" name="do" value="foto">
        </div>
      </form>
    <?php endforeach; ?>
    </div>
    <?php if (!$modelos): ?><p class="muted">Los modelos aparecen cuando hay autos escaneados o consultados.</p><?php endif;
    pie();
    exit;
}

// ---------- launcher de la tablet
if ($p === 'launcher') {
    $c = launcher_config();
    $tiles = $c['tiles'];
    while (count($tiles) < 6) $tiles[] = ['id' => '', 'titulo' => '', 'subtitulo' => '', 'tipo' => 'web', 'destino' => '', 'video' => ''];
    cabeza('Launcher de la tablet', 'launcher');
    ?>
    <p class="muted">Cada botón muestra su <b>foto</b>; al tocarlo, el fondo pasa a su <b>video</b> y cuando termina se abre la app. Los botones de la pantalla de inicio. Para una app instalada, el destino es su paquete (RentScan: <span class="mono">com.imjotag.rentscan</span>). Para una página, el link completo. Dejá el nombre vacío para no mostrar el botón.</p>
    <form method="post" class="card form" style="max-width:none">
      <input type="hidden" name="csrf" value="<?= csrf() ?>">
      <label style="max-width:220px">PIN para "Otras apps"<input name="pin" value="<?= e($c['pin']) ?>" inputmode="numeric" maxlength="8"></label>
      <div class="tiles">
      <?php foreach ($tiles as $i => $t): ?>
        <div class="tile" style="--i:<?= $i ?>">
          <input type="hidden" name="t[<?= $i ?>][id]" value="<?= e($t['id']) ?>">
          <input type="hidden" name="t[<?= $i ?>][video]" value="<?= e($t['video']) ?>">
          <input type="hidden" name="t[<?= $i ?>][foto]" value="<?= e($t['foto'] ?? '') ?>">
          <div class="prev2">
            <div class="prev"><?php if (!empty($t['foto']) && is_file(VIDEOS_DIR . '/' . $t['foto'])): ?><img src="video.php?v=<?= e(rawurlencode($t['foto'])) ?>" alt=""><?php else: ?><span class="muted small">Sin foto</span><?php endif; ?><b>Botón</b></div>
            <div class="prev"><?php if ($t['video'] && is_file(VIDEOS_DIR . '/' . $t['video'])): ?><video src="video.php?v=<?= e(rawurlencode($t['video'])) ?>" autoplay muted loop playsinline></video><?php else: ?><span class="muted small">Sin video</span><?php endif; ?><b>Al tocar</b></div>
          </div>
          <label>Nombre<input name="t[<?= $i ?>][titulo]" value="<?= e($t['titulo']) ?>" placeholder="Ej: RentWork"></label>
          <label>Texto chico<input name="t[<?= $i ?>][subtitulo]" value="<?= e($t['subtitulo']) ?>"></label>
          <label>Abre
            <select name="t[<?= $i ?>][tipo]">
              <?php foreach (['web' => 'Una página web', 'app' => 'Una app instalada', 'camara' => 'La cámara'] as $k => $v): ?>
                <option value="<?= $k ?>" <?= $t['tipo'] === $k ? 'selected' : '' ?>><?= $v ?></option>
              <?php endforeach; ?>
            </select></label>
          <label>Link o paquete<input name="t[<?= $i ?>][destino]" value="<?= e($t['destino']) ?>" placeholder="https://… o com.empresa.app"></label>
          <?php if ($t['id'] !== ''): ?>
            <div class="row" style="gap:8px;margin:0">
              <label class="file"><input type="file" accept="image/*" onchange="subirFoto(this, '<?= e($t['id']) ?>')"><span><?= !empty($t['foto']) ? 'Cambiar foto' : 'Subir foto' ?></span></label>
              <label class="file"><input type="file" accept="video/mp4,video/webm" onchange="subirVideo(this, '<?= e($t['id']) ?>')"><span><?= $t['video'] ? 'Cambiar video' : 'Subir video' ?></span></label>
            </div>
            <span class="muted small vprog"></span>
            <label class="small"><input type="checkbox" name="t[<?= $i ?>][quitar]" value="1" style="display:inline;width:auto"> Quitar botón</label>
          <?php else: ?><span class="muted small">Guardá para poder subirle video</span><?php endif; ?>
        </div>
      <?php endforeach; ?>
      </div>
      <button name="do" value="launcher">Guardar</button>
    </form>
    <script>
    async function subirFoto(input, id) {
      const f = input.files[0]; if (!f) return;
      const prog = input.closest('.tile').querySelector('.vprog');
      prog.textContent = 'Subiendo foto…';
      const img = new Image(); const url = URL.createObjectURL(f);
      await new Promise((ok, mal) => { img.onload = ok; img.onerror = mal; img.src = url; });
      const k = Math.min(1, 1200 / Math.max(img.naturalWidth || 1200, img.naturalHeight || 1200));
      const c = document.createElement('canvas'); c.width = Math.round((img.naturalWidth || 1200) * k); c.height = Math.round((img.naturalHeight || 800) * k);
      const g = c.getContext('2d'); g.fillStyle = '#fff'; g.fillRect(0, 0, c.width, c.height); g.drawImage(img, 0, 0, c.width, c.height);
      const blob = await new Promise(r => c.toBlob(r, 'image/jpeg', 0.86));
      const fd = new FormData();
      fd.append('csrf', '<?= csrf() ?>'); fd.append('do', 'video_parte'); fd.append('cual', 'foto'); fd.append('id', id);
      fd.append('n', 0); fd.append('total', 1); fd.append('ext', 'jpg'); fd.append('parte', blob, 'foto.jpg');
      const r = await (await fetch('panel.php', { method: 'POST', body: fd })).json();
      prog.textContent = r.ok ? 'Listo' : 'Error al subir';
      if (r.ok) setTimeout(() => location.reload(), 500);
    }
    async function subirVideo(input, id) {
      const f = input.files[0]; if (!f) return;
      const prog = input.closest('.tile').querySelector('.vprog');
      const parte = 1024 * 1024, total = Math.ceil(f.size / parte);
      const ext = /\.webm$/i.test(f.name) ? 'webm' : 'mp4';
      for (let n = 0; n < total; n++) {
        const fd = new FormData();
        fd.append('csrf', '<?= csrf() ?>'); fd.append('do', 'video_parte'); fd.append('id', id);
        fd.append('n', n); fd.append('total', total); fd.append('ext', ext);
        fd.append('parte', f.slice(n * parte, (n + 1) * parte), 'parte');
        const r = await (await fetch('panel.php', { method: 'POST', body: fd })).json();
        if (!r.ok) { prog.textContent = 'Error al subir'; return; }
        prog.textContent = 'Subiendo ' + Math.round(100 * (n + 1) / total) + '%';
      }
      prog.textContent = 'Listo';
      setTimeout(() => location.reload(), 600);
    }
    </script>
    <?php pie();
    exit;
}

// ---------- escaneos sin VIN
if ($p === 'sinvin') {
    cabeza('Escaneos sin vincular', 'sinvin');
    $lista = [];
    foreach (archivos_sin_vin() as $f) foreach ((leer_json($f)['escaneos'] ?? []) as $i => $s) $lista[] = [basename($f), $i, $s];
    usort($lista, fn($x, $y) => strcmp($y[2]['fecha'], $x[2]['fecha']));
    ?>
    <p class="muted">Autos que no informaron el chasis. Escribí la matrícula (o el chasis) del auto y el escaneo pasa a su ficha.</p>
    <datalist id="mats"><?php foreach (todos_los_autos() as $a) if (!empty($a['carflow']['matricula'])) echo '<option value="' . e($a['carflow']['matricula']) . '">' . e(modelo_de($a)) . '</option>'; ?></datalist>
    <?php foreach ($lista as $k => [$file, $i, $s]): ?>
      <div class="scan" style="--i:<?= $k ?>">
        <div class="sv">
          <div>
            <b><?= e(fecha_corta($s['fecha'])) ?></b>
            <span class="pill <?= $s['fallas'] ? 'bad' : 'ok' ?>"><?= $s['fallas'] ? count($s['fallas']) . ' fallas' : 'Sin fallas' ?></span>
            <?php if ($s['check'] !== null): ?><span class="pill <?= $s['check'] ? 'bad' : 'ok' ?>">Check <?= $s['check'] ? 'encendido' : 'apagado' ?></span><?php endif; ?>
            <div class="muted small"><?= e(trim($s['accion'] . ' · ' . $s['bateria'] . ' · ' . $s['protocolo'] . ' · ' . $s['equipo'], ' ·')) ?></div>
            <?php if ($s['fallas']): ?><div class="small"><?= e(implode(', ', array_column($s['fallas'], 'codigo'))) ?></div><?php endif; ?>
          </div>
          <form method="post" class="search" style="min-width:0;flex:0 1 380px">
            <input type="hidden" name="csrf" value="<?= csrf() ?>"><input type="hidden" name="archivo" value="<?= e($file) ?>"><input type="hidden" name="i" value="<?= $i ?>">
            <input name="auto" list="mats" placeholder="Matrícula o chasis" required style="text-transform:uppercase">
            <button name="do" value="vincular">Vincular</button>
            <button name="do" value="borrar_sinvin" class="ghost" formnovalidate onclick="return confirm('¿Borrar este escaneo?')">Borrar</button>
          </form>
        </div>
      </div>
    <?php endforeach; ?>
    <?php if (!$lista): ?><p class="muted">No hay escaneos sin vincular.</p><?php endif;
    pie();
    exit;
}

// ---------- importar flota
if ($p === 'importar') {
    cabeza('Importar flota', 'importar');
    ?>
    <p class="muted">Subí el listado de <b>Disponibilidad</b> de CarFlow (.xls, .xlsx o .csv). El archivo se lee en tu navegador y al servidor solo van chasis, matrícula, marca, modelo, año, color, km, estado, oficina, contrato y seguro: los importes y amortizaciones no se suben.</p>
    <div class="card lote">
      <label class="file"><input type="file" id="xls" accept=".xls,.xlsx,.csv"><span>Elegir listado</span></label>
      <label class="small"><input type="checkbox" id="vendidos" style="display:inline;width:auto"> Incluir vendidos</label>
      <div id="estado" class="muted small" style="flex-basis:100%"></div>
      <div style="flex-basis:100%;height:8px;background:var(--soft);border-radius:4px;overflow:hidden"><div id="barra" style="height:100%;width:0;background:var(--a);transition:width .3s"></div></div>
    </div>
    <script src="assets/xlsx.full.min.js"></script>
    <script>
    const COLS = { // columna del listado -> campo
      'nº chasis': 'chasis', 'vehículo': 'codigo', 'marca': 'marca', 'modelo': 'modelo', 'modelo particular': 'version',
      'año': 'anio', 'flota': 'flota', 'matrícula': 'matricula', 'color': 'color', 'nº motor': 'motor', 'padrón': 'padron',
      'kms actuales': 'km', 'estado actual': 'estado', 'oficina beneficiaria a': 'oficina', 'contrato actual': 'contrato',
      'cobertura': 'cobertura', 'aseguradora': 'aseguradora', 'póliza': 'poliza', 'término': 'poliza_vence'
    };
    document.getElementById('xls').addEventListener('change', async (ev) => {
      const est = document.getElementById('estado'), barra = document.getElementById('barra');
      const file = ev.target.files[0]; if (!file) return;
      est.textContent = 'Leyendo ' + file.name + '…';
      const wb = XLSX.read(await file.arrayBuffer(), { type: 'array' });
      const rows = XLSX.utils.sheet_to_json(wb.Sheets[wb.SheetNames[0]], { header: 1, raw: false, defval: '' });
      const hi = rows.findIndex(r => r.some(c => String(c).trim().toLowerCase() === 'nº chasis'));
      if (hi < 0) { est.textContent = 'No encontré la columna "Nº Chasis" en el listado'; return; }
      const head = rows[hi].map(c => String(c).trim().toLowerCase());
      const incluirVendidos = document.getElementById('vendidos').checked;
      const autos = [];
      for (const r of rows.slice(hi + 1)) {
        const o = {};
        head.forEach((h, i) => { if (COLS[h] && o[COLS[h]] === undefined) o[COLS[h]] = String(r[i] ?? '').trim(); });
        if (!o.chasis || o.chasis.replace(/\s/g, '').length !== 17) continue;
        if (!incluirVendidos && /^vendid/i.test(o.estado || '')) continue;
        autos.push(o);
      }
      let hechos = 0;
      for (let i = 0; i < autos.length; i += 150) {
        const fd = new FormData();
        fd.append('csrf', '<?= csrf() ?>'); fd.append('do', 'importar');
        fd.append('filas', JSON.stringify(autos.slice(i, i + 150)));
        const r = await (await fetch('panel.php', { method: 'POST', body: fd })).json();
        hechos += r.n || 0;
        barra.style.width = Math.round(100 * Math.min(i + 150, autos.length) / autos.length) + '%';
        est.textContent = 'Importando… ' + hechos + ' de ' + autos.length;
      }
      est.innerHTML = '<b style="color:var(--ok)">Listo: ' + hechos + ' autos importados.</b> <a href="?p=modelos" style="color:var(--a);font-weight:600">Ir a cargar las fotos de los modelos</a>';
    });
    </script>
    <?php pie();
    exit;
}

// ---------- marcas y logos
if ($p === 'marcas') {
    $marcas = [];
    foreach (todos_los_autos() as $a) { $m = marca_de($a); if ($m !== '') $marcas[$m] = ($marcas[$m] ?? 0) + 1; }
    foreach (glob(LOGOS_DIR . '/*.png') ?: [] as $f) { $sl = basename($f, '.png'); if (!array_filter(array_keys($marcas), fn($m) => modelo_slug($m) === $sl)) $marcas[strtoupper(str_replace('-', ' ', $sl))] = 0; }
    ksort($marcas);
    cabeza('Marcas', 'marcas');
    ?>
    <p class="muted">El logo aparece en la tablet mientras escanea el auto. Mejor PNG o SVG con fondo transparente.</p>
    <?= carga_lote('logo_lote', 'Subir varios logos', 'Elegí todos los archivos juntos. El nombre del archivo es la marca: renault.png, toyota.svg, chevrolet.jpg…') ?>
    <form method="post" enctype="multipart/form-data" class="card row" style="align-items:end">
      <input type="hidden" name="csrf" value="<?= csrf() ?>"><input type="hidden" name="do" value="logo">
      <label style="flex:1">Marca<input name="marca" placeholder="Ej: Renault" required></label>
      <label class="file"><input type="file" name="logo" accept="image/*" required onchange="this.form.submit()"><span>Subir logo</span></label>
    </form>
    <div class="grid logos">
    <?php $i = 0; foreach ($marcas as $m => $n): $sl = logo_de($m); ?>
      <form method="post" enctype="multipart/form-data" class="car model" style="--i:<?= $i++ ?>">
        <input type="hidden" name="csrf" value="<?= csrf() ?>"><input type="hidden" name="marca" value="<?= e($m) ?>"><input type="hidden" name="do" value="logo">
        <div class="pic logo"><?= $sl ? '<img src="foto.php?l=' . e($sl) . '&t=' . filemtime(LOGOS_DIR . "/$sl.png") . '" alt="">' : '<span class="muted">Sin logo</span>' ?></div>
        <div class="info"><b><?= e($m) ?></b><span class="muted small"><?= $n ?> auto<?= $n === 1 ? '' : 's' ?></span>
          <label class="file"><input type="file" name="logo" accept="image/*" onchange="this.form.submit()"><span><?= $sl ? 'Cambiar logo' : 'Subir logo' ?></span></label></div>
      </form>
    <?php endforeach; ?>
    </div>
    <?php pie();
    exit;
}

// ---------- ajustes
cabeza('Ajustes', 'ajustes');
?>
<form method="post" class="card form">
  <input type="hidden" name="csrf" value="<?= csrf() ?>">
  <h2>CarFlow</h2>
  <p class="muted small">Se usan solo desde este servidor para traer la ficha del auto por chasis. Las contraseñas no se vuelven a mostrar.</p>
  <div class="two">
    <label>Acceso web: usuario <small>(la ventanita del navegador al abrir sixt.hxapps.com)</small><input name="web_user" value="<?= e($aj['web_user'] ?? '') ?>"></label>
    <label>Acceso web: contraseña<input type="password" name="web_pass" placeholder="<?= empty($aj['web_pass']) ? '' : 'guardada' ?>"></label>
    <label>Usuario de CarFlow <small>(el del login)</small><input name="carflow_user" value="<?= e($aj['carflow_user'] ?? '') ?>"></label>
    <label>Contraseña de CarFlow<input type="password" name="carflow_pass" placeholder="<?= empty($aj['carflow_pass']) ? '' : 'guardada' ?>"></label>
  </div>
  <h2>Panel</h2>
  <label>Nueva contraseña del panel <small>(dejar vacío para no cambiarla)</small><input type="password" name="panel_pass" minlength="6"></label>
  <button name="do" value="ajustes">Guardar</button>
</form>
<?php pie();

function estilos(): string
{
    return <<<CSS
:root{--a:#f26b1d;--ink:#1b1f24;--mut:#6b7280;--line:#e6e8eb;--soft:#f6f7f9;--ok:#16a34a;--bad:#dc2626}
*{box-sizing:border-box}body{margin:0;font:15px/1.5 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;color:var(--ink);background:#fff}
a{color:inherit;text-decoration:none}.muted{color:var(--mut)}.small{font-size:13px}.mono{font-family:ui-monospace,Menlo,Consolas,monospace;font-size:13px}
.top{display:flex;align-items:center;gap:28px;padding:14px 28px;border-bottom:1px solid var(--line);position:sticky;top:0;background:rgba(255,255,255,.92);backdrop-filter:blur(8px);z-index:5}
.brand{display:flex;align-items:center;gap:10px;font-weight:800;font-size:20px;letter-spacing:-.3px}.brand b{color:var(--a)}.brand.big{font-size:28px;justify-content:center;margin-bottom:8px}
.ring{width:22px;height:22px;border-radius:50%;border:3px solid var(--line);border-top-color:var(--a);display:inline-block}.ring.spin,.brand:hover .ring{animation:spin 1.1s linear infinite}
.top nav{display:flex;gap:4px;flex:1}.top nav a{padding:7px 14px;border-radius:9px;color:var(--mut);transition:.2s}.top nav a:hover{background:var(--soft);color:var(--ink)}.top nav a.on{background:#fff4ec;color:var(--a);font-weight:600}
.top form{margin:0}button.link{background:none;color:var(--mut);padding:0;font-weight:500}
main{max-width:1200px;margin:0 auto;padding:26px 28px 60px;animation:rise .35s ease both}
h1{margin:0;font-size:30px;letter-spacing:-.5px}h2{font-size:19px;margin:30px 0 12px}
input{display:block;width:100%;margin-top:4px;padding:11px 13px;border:1px solid var(--line);border-radius:10px;font:inherit;transition:.2s}
input:focus{outline:none;border-color:var(--a);box-shadow:0 0 0 3px rgba(242,107,29,.15)}
button{background:var(--a);color:#fff;border:0;padding:11px 18px;border-radius:10px;font:inherit;font-weight:600;cursor:pointer;transition:transform .1s,filter .2s;white-space:nowrap}
button:hover{filter:brightness(1.06)}button:active{transform:scale(.97)}button.ghost{background:#fff;color:var(--ink);border:1px solid var(--line)}
.row{display:flex;gap:14px;flex-wrap:wrap;margin-bottom:20px}.search{display:flex;gap:8px;flex:1;min-width:300px;margin:0}.search input{margin:0}
.grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(270px,1fr));gap:16px}
.car{display:block;border:1px solid var(--line);border-radius:18px;overflow:hidden;background:#fff;transition:transform .2s,box-shadow .2s;animation:rise .4s ease both;animation-delay:calc(var(--i,0)*40ms)}
.car:hover{transform:translateY(-3px);box-shadow:0 10px 30px rgba(0,0,0,.07)}
.pic{background:var(--soft);aspect-ratio:16/9;display:flex;align-items:center;justify-content:center;overflow:hidden}.pic img{width:100%;height:100%;object-fit:cover}
.pic .sil{width:62%}.pic.logo{aspect-ratio:2/1;background:#fff;border-bottom:1px solid var(--line)}.pic.logo img{width:auto;height:70%;object-fit:contain}.car:hover .sil circle:nth-of-type(odd){animation:spin 1s linear infinite;transform-box:fill-box;transform-origin:center}
.info{padding:14px 16px;display:flex;flex-direction:column;gap:3px}img.mini{height:18px;vertical-align:-3px;margin-right:6px}
.plate{display:inline-block;align-self:flex-start;font-weight:800;letter-spacing:1px;border:2px solid var(--ink);border-radius:6px;padding:0 8px;font-size:14px}.plate.big{font-size:22px;margin:8px 0}
.chips{display:flex;gap:8px;align-items:center;flex-wrap:wrap;margin-top:6px}
.pill{display:inline-block;padding:2px 10px;border-radius:20px;font-size:12px;font-weight:600;background:var(--soft);color:var(--mut)}.pill.ok{background:#e9f8ef;color:var(--ok)}.pill.bad{background:#fdecec;color:var(--bad)}.pill.rent{background:#fff4ec;color:var(--a)}
.hero{display:grid;grid-template-columns:minmax(260px,460px) 1fr;gap:28px;align-items:center}.pic.big{border-radius:20px}
@media(max-width:760px){.hero{grid-template-columns:1fr}}
.kv{display:grid;grid-template-columns:repeat(auto-fill,minmax(210px,1fr));gap:10px}.kv div{background:var(--soft);border-radius:12px;padding:10px 14px;animation:rise .35s ease both;animation-delay:calc(var(--i,0)*25ms)}
.kv span,.live span{display:block;font-size:12px;color:var(--mut)}
.scan{border:1px solid var(--line);border-radius:14px;margin-bottom:10px;animation:rise .35s ease both;animation-delay:calc(var(--i,0)*40ms)}
.scan summary{cursor:pointer;padding:14px 16px;display:flex;gap:12px;align-items:center;flex-wrap:wrap}
.dtc{display:grid;grid-template-columns:110px 1fr auto;gap:12px;padding:10px 16px;border-top:1px solid var(--line)}
.live{display:grid;grid-template-columns:repeat(auto-fill,minmax(150px,1fr));gap:8px;padding:12px 16px;border-top:1px solid var(--line)}.live div{background:var(--soft);border-radius:10px;padding:8px 12px}
.model .info{gap:6px}label.file{display:inline-block;margin-top:6px;cursor:pointer}label.file input{display:none}label.file span{display:inline-block;background:var(--a);color:#fff;padding:8px 14px;border-radius:9px;font-weight:600;font-size:14px}
.card{border:1px solid var(--line);border-radius:18px;padding:22px}.form{max-width:760px}.form h2{margin-top:6px}.form label{display:block;font-size:13px;color:var(--mut);margin-bottom:12px}
.two{display:grid;grid-template-columns:1fr 1fr;gap:0 16px}@media(max-width:700px){.two{grid-template-columns:1fr}}
.flash{background:#fff4ec;border:1px solid #fbd3b8;color:#9a3f0b;padding:12px 16px;border-radius:12px;margin-bottom:18px;animation:rise .3s ease both}
.err{color:var(--bad)}
.tiles{display:grid;grid-template-columns:repeat(auto-fill,minmax(250px,1fr));gap:14px;margin:6px 0 18px}
.tile{border:1px solid var(--line);border-radius:16px;padding:14px;animation:rise .35s ease both;animation-delay:calc(var(--i,0)*40ms)}
.tile .prev{aspect-ratio:16/9;border-radius:12px;background:var(--soft);display:flex;align-items:center;justify-content:center;overflow:hidden;margin-bottom:10px}
.tile video,.tile .prev img{width:100%;height:100%;object-fit:cover}
.prev2{display:grid;grid-template-columns:1fr 1fr;gap:8px}.prev2 .prev{position:relative;margin-bottom:10px}.prev2 b{position:absolute;left:6px;bottom:4px;font-size:11px;color:#fff;text-shadow:0 1px 2px #000}
select{display:block;width:100%;margin-top:4px;padding:11px 13px;border:1px solid var(--line);border-radius:10px;font:inherit;background:#fff}
.sv{display:flex;gap:16px;align-items:center;justify-content:space-between;flex-wrap:wrap;padding:14px 16px}
.lote{display:flex;flex-wrap:wrap;gap:8px 16px;align-items:center;margin-bottom:20px}.lote .res{flex-basis:100%;list-style:none;margin:0;padding:0}
.lote li{padding:6px 0;border-top:1px solid var(--line);animation:rise .3s ease both}.lote li.ok span{color:var(--ok)}.lote li.bad span{color:var(--bad)}
.lote .ver{display:inline-block;margin-top:10px;color:var(--a);font-weight:600}
body.login{min-height:100vh;display:grid;place-items:center;background:var(--soft)}.login-card{width:360px;background:#fff;animation:pop .45s cubic-bezier(.2,1.4,.4,1) both;text-align:center}
.login-card h2{margin:10px 0 0}.login-card button{width:100%;margin-top:12px}
@keyframes rise{from{opacity:0;transform:translateY(8px)}to{opacity:1;transform:none}}
@keyframes pop{from{opacity:0;transform:scale(.94)}to{opacity:1;transform:none}}
@keyframes spin{to{transform:rotate(360deg)}}
@media(prefers-reduced-motion:reduce){*{animation:none!important;transition:none!important}}
CSS;
}
