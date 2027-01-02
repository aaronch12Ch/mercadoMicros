"""Revisa los nombres de archivos y carpetas (sección 4 de la especificación)."""
import re
import subprocess
import sys

TOOL_FILES = {"pom.xml", "application.yml", "Dockerfile", "compose.yml", "render.yaml",
              ".gitignore", ".dockerignore", ".env.example", "README.md"}
PASCAL = re.compile(r"[A-Z][A-Za-z0-9]*(\.[a-z0-9]+)+")
MIGRATION = re.compile(r"V[0-9]+__[A-Z][A-Za-z0-9]*\.sql")
CAMEL = re.compile(r"\.?[a-z][A-Za-z0-9]*")
SERVICE = re.compile(r"[A-Z][A-Za-z0-9]*(Service|Gateway)")


def problems(path):
    """Recibe la ruta de un archivo y devuelve un texto por cada nombre no permitido."""
    *folders, name = path.split("/")
    for depth, folder in enumerate(folders):
        if not (CAMEL.fullmatch(folder) or (depth == 0 and SERVICE.fullmatch(folder))):
            yield f"carpeta '{folder}' en {path}"
    if name not in TOOL_FILES and not PASCAL.fullmatch(name) and not MIGRATION.fullmatch(name):
        yield f"archivo {path}"


def main():
    """Revisa todos los archivos del repositorio; termina con error si alguno no cumple."""
    command = ["git", "ls-files", "--cached", "--others", "--exclude-standard"]
    files = subprocess.run(command, capture_output=True, text=True, check=True).stdout.splitlines()
    found = [problem for path in files for problem in problems(path)]
    for problem in found:
        print("Nombre no permitido:", problem)
    print(f"{len(files)} archivos revisados, {len(found)} problemas")
    sys.exit(1 if found else 0)


if __name__ == "__main__":
    main()
