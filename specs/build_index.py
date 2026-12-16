#!/usr/bin/env python3
"""Genera specs/index.html: panel de control de las especificaciones de Tabala.

Lee cada specs/<slug>/spec.json y el estado de implementación de specs/status.json,
y escribe un único HTML autocontenido (abre directamente con doble clic, sin servidor).

Uso:  python3 specs/build_index.py
"""
import json
import re
from datetime import date
from pathlib import Path

SPECS_DIR = Path(__file__).resolve().parent
TEMPLATE = SPECS_DIR / "index.template.html"
OUTPUT = SPECS_DIR / "index.html"
STATUS_FILE = SPECS_DIR / "status.json"
VALID_STATES = {"done", "wip", "todo"}
LEGACY_ROUTES = {
    "entra": "login", "configuracio-inicial": "consent-setup", "el-meu-perfil": "my-profile",
    "calendari": "calendar", "contractacions": "contracts", "membres": "members",
    "organigrama": "org-chart", "inventari": "inventory", "configuracio": "settings",
}
# Only match standalone paths, not asset names, label pairs or API segments.
OLD_PATH = re.compile(r"(?<![\w/-])/(" + "|".join(LEGACY_ROUTES) + r")(?![\w-])")


def check_routes(path: Path, text: str) -> None:
    match = OLD_PATH.search(text)
    if match:
        raise SystemExit(f"{path}: replace {match[0]} with /{LEGACY_ROUTES[match[1]]}")


def prerequisites(overview: str, slugs: list[str], own: str) -> list[str]:
    """Slugs mencionados dentro del bloque **Prerequisites** del overview."""
    match = re.search(r"\*\*Prerequisites?\*\*(.*?)(\n\n\*\*|\Z)", overview, re.S)
    block = match.group(1) if match else ""
    return sorted(s for s in slugs if s != own and s in block)


def phase_of(spec: dict) -> str:
    for text in (spec.get("summary", ""), spec.get("overview", "")):
        found = re.search(r"Fase (\d)", text)
        if found:
            # La Fase 1 es la base de plataforma.
            return "Plataforma" if found.group(1) == "1" else f"Fase {found.group(1)}"
    return "Plataforma"


def screenshot_of(slug: str, spec: dict) -> str | None:
    for image in spec.get("images", []):
        path = image.get("path") if isinstance(image, dict) else None
        if path:
            return f"{slug}/{path}"
    return None


def main() -> None:
    status = json.loads(STATUS_FILE.read_text(encoding="utf-8")) if STATUS_FILE.exists() else {}
    spec_files = sorted(SPECS_DIR.glob("*/spec.json"))
    slugs = [f.parent.name for f in spec_files]
    specs = []

    for spec_file in spec_files:
        slug = spec_file.parent.name
        source = spec_file.read_text(encoding="utf-8")
        check_routes(spec_file, source)
        rendered = spec_file.with_suffix(".html")
        if rendered.exists():
            check_routes(rendered, rendered.read_text(encoding="utf-8"))
        spec = json.loads(source)
        spec_status = status.get("specs", {}).get(slug, {})
        task_states = spec_status.get("tasks", {})
        for task_id, state in task_states.items():
            if state not in VALID_STATES:
                raise SystemExit(f"status.json: estado «{state}» no válido en {slug}/{task_id}")

        scope = spec.get("client_scope", {})
        specs.append({
            "slug": slug,
            "name": spec.get("feature_name", slug),
            "summary": spec.get("summary", ""),
            "phase": phase_of(spec),
            "kind": "platform" if slug.startswith("platform-") else "feature",
            "scope": {k: bool(scope.get(k)) for k in ("server", "web", "android", "desktop", "ios")},
            "publicApi": bool(scope.get("external_public_api")),
            "deps": [d for d in prerequisites(spec.get("overview", ""), slugs, slug)
                     if d not in spec_status.get("ignore_deps", [])],
            "endpoints": [
                {"method": e.get("method", ""), "path": e.get("path", ""), "name": e.get("name", "")}
                for e in spec.get("endpoints", [])
            ],
            "components": len(spec.get("components", [])),
            "screens": len(spec.get("images", [])),
            "screenshot": screenshot_of(slug, spec),
            "note": spec_status.get("note", ""),
            "tasks": [
                {
                    "id": t.get("id", ""),
                    "title": t.get("title", ""),
                    "target": t.get("target", ""),
                    "module": t.get("module", ""),
                    "state": task_states.get(t.get("id", ""), "todo"),
                }
                for t in spec.get("tasks", [])
            ],
            "href": f"{slug}/spec.html",
        })

    data = {
        "generatedAt": date.today().isoformat(),
        "reviewedAt": status.get("reviewed_at", ""),
        "reviewedNote": status.get("reviewed_note", ""),
        "buildOrder": status.get("build_order", []),
        "specs": specs,
    }
    payload = json.dumps(data, ensure_ascii=False).replace("</", "<\\/")
    html = TEMPLATE.read_text(encoding="utf-8").replace("/*__DATA__*/null", payload)
    OUTPUT.write_text(html, encoding="utf-8")
    print(f"index.html generado con {len(specs)} especificaciones.")


if __name__ == "__main__":
    main()
