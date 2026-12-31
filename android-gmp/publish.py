"""Publish only the signed Android artifact; no credentials are put in the APK."""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import shutil
import sys

FOLDER = Path('android-release')
REPO = os.environ.get('GITHUB_REPOSITORY', 'mariogonzalez-890918/SKU_RFQ')
CODE = int(os.environ['GMP_ANDROID_VERSION_CODE'])
TAG = f'android-v3.4.0-b{CODE}'
APK = 'GMP_ERP_Android_3.4.0.apk'


def gh(*args, check=True):
    return subprocess.run(['gh', *args, '--repo', REPO], check=check, capture_output=True, text=True)


def prepare():
    binary = FOLDER / APK
    digest = hashlib.sha256(binary.read_bytes()).hexdigest()
    (FOLDER / 'SHA256SUMS.txt').write_text(f'{digest}  {APK}\n', encoding='utf-8')
    metadata = {
        'packageName': 'com.grupomipan.gmperp', 'versionName': '3.4.0', 'versionCode': CODE,
        'url': f'https://github.com/{REPO}/releases/download/{TAG}/{APK}',
        'size': binary.stat().st_size, 'sha256': digest,
    }
    (FOLDER / 'update.json').write_text(json.dumps(metadata, indent=2) + '\n', encoding='utf-8')
    (FOLDER / 'LEEME_ANDROID.txt').write_text(
        'GMP ERP para Android 3.4.0\n\n'
        'Instala GMP_ERP_Android_3.4.0.apk en tablets o celulares Android 10 o superior.\n'
        'Red local: http://192.178.0.220:8080/\n'
        'ZeroTier: http://10.82.173.226:8080/ (ZeroTier debe estar conectado).\n'
        'Elige Conectar con GMP y entra con tu usuario habitual del ERP.\n'
        'En tablets se muestra en horizontal; en celulares permite la rotación normal.\n'
        'Los reportes descargados quedan en Descargas/GMP. Para imprimir, usa Imprimir/PDF.\n'
        'Las mejoras del ERP se reciben desde el servidor. La app consulta nuevas APK en GitHub.\n'
        'Android requiere autorizar la instalación inicial y confirmar las actualizaciones de APK.\n'
        'Esta APK no se instala en iPhone; en iPhone se usa la versión web del ERP.\n', encoding='utf-8')


def publish():
    notes = FOLDER / 'release-notes.md'
    notes.write_text(
        '# GMP ERP para Android 3.4.0\n\n'
        'Descarga **GMP_ERP_Android_3.4.0.apk** e instálala en tu tablet o celular Android 10 o superior.\n\n'
        '- Menú propio, sin barra de Chrome.\n'
        '- Tablets en horizontal; celulares con rotación normal.\n'
        '- Conexión automática, local o ZeroTier; direcciones editables.\n'
        '- Mismo usuario, permisos y datos del ERP.\n'
        '- Descarga de reportes a Descargas/GMP e impresión con el servicio de Android.\n'
        '- Consulta automática de nuevas APK firmadas por GMP.\n\n'
        'Local: `192.178.0.220:8080` · ZeroTier: `10.82.173.226:8080`.\n\n'
        'Fuera de la red local, ZeroTier debe estar conectado. Android solicita confirmar la instalación. '
        'La APK es para Android; iPhone utiliza la versión web.\n', encoding='utf-8')
    assets = [str(FOLDER / item) for item in (APK, 'SHA256SUMS.txt', 'update.json', 'LEEME_ANDROID.txt', 'verificacion-firma.txt')]
    if gh('release', 'view', TAG, check=False).returncode:
        gh('release', 'create', TAG, '--target', os.environ.get('GITHUB_SHA', 'main'), '--title', f'GMP Android 3.4.0 · {CODE}', '--notes-file', str(notes), '--latest=false')
    gh('release', 'upload', TAG, *assets, '--clobber')
    if gh('release', 'view', 'android-latest', check=False).returncode:
        gh('release', 'create', 'android-latest', '--target', os.environ.get('GITHUB_SHA', 'main'), '--title', 'GMP Android · Actualización automática', '--notes', 'Canal estable de actualización de GMP Android. La APK está en las versiones android-v.', '--latest=false')
    alias = FOLDER / 'GMP_ERP_Android.apk'
    shutil.copy2(FOLDER / APK, alias)
    gh('release', 'upload', 'android-latest', str(alias), '--clobber')
    # Keep the tablet download visible beside the user's Windows executables.
    response = subprocess.run(['gh', 'api', f'repos/{REPO}/releases?per_page=50'], check=True, capture_output=True, text=True)
    windows = next((release for release in json.loads(response.stdout)
                    if not release['draft'] and not release['prerelease']
                    and any(asset['name'] == 'GMP_ERP.exe' for asset in release['assets'])), None)
    if windows:
        gh('release', 'upload', windows['tag_name'], str(FOLDER / APK), '--clobber')
    # Switch the stable channel only after the complete, signed versioned release exists.
    gh('release', 'upload', 'android-latest', str(FOLDER / 'update.json'), '--clobber')
    print(f'APK publicada: https://github.com/{REPO}/releases/tag/{TAG}')


if __name__ == '__main__':
    {'prepare': prepare, 'publish': publish}[sys.argv[1]]()
