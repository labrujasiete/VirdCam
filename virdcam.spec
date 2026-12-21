# Empaquetado de VirdCam para Windows con PyInstaller.
#
#   .venv\Scripts\python -m PyInstaller virdcam.spec --noconfirm
#
# Deja la app en dist\VirdCam\ (VirdCam.exe + carpeta _internal). Se usa una carpeta y
# no un solo .exe porque así abre al instante: un .exe único tendría que descomprimir
# cientos de MB cada vez que se abre.
from PyInstaller.utils.hooks import collect_data_files, collect_dynamic_libs, collect_submodules

datos = [
    ("virdcam.ico", "."),
    ("modelos/*.tflite", "modelos"),
]
datos += collect_data_files("mediapipe", excludes=["**/*.pyc", "**/testdata/**"])
binarios = collect_dynamic_libs("mediapipe")

# pygrabber usa clases COM generadas por comtypes (comtypes.gen).
ocultos = collect_submodules("comtypes.gen") + collect_submodules("mediapipe.tasks.python")

a = Analysis(
    ["virdcam.py"],
    pathex=[],
    binaries=binarios,
    datas=datos,
    hiddenimports=ocultos,
    excludes=["tkinter", "IPython", "pytest", "PySide6.QtWebEngineCore", "PySide6.Qt3DCore"],
    noarchive=False,
)
pyz = PYZ(a.pure)
exe = EXE(
    pyz,
    a.scripts,
    [],
    exclude_binaries=True,
    name="VirdCam",
    icon="virdcam.ico",
    console=False,
    upx=False,
    version=None,
)
coleccion = COLLECT(exe, a.binaries, a.datas, name="VirdCam", upx=False)
