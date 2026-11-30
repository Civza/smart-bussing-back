"""Contract of POST /api/dlp/scan as DlpValidationService (Spring) consumes it."""
import csv

import pytest
from fastapi.testclient import TestClient

import export_anonymizer
import main

client = TestClient(main.app)


def scan(text):
    return client.post("/api/dlp/scan", json={"text": text, "user_email": "t@test.mx", "route_id": 1})


def test_health_reports_datafog_available():
    body = client.get("/health").json()
    assert body["status"] == "UP"
    assert body["datafog_available"] is True


@pytest.mark.parametrize("text", [
    "Llegó puntual y limpio",
    "La ruta 12 pasó a las 7:30",
    "Sale el 2026-11-29 desde la parada 3",
])
def test_clean_comment_is_safe(text):
    body = scan(text).json()
    assert body["is_safe"] is True
    assert body["anonymized_text"] == text


def test_profanity_is_obscene_content():
    body = scan("El chofer es un idiota").json()
    assert body["is_safe"] is False
    assert body["violation_type"] == "OBSCENE_CONTENT"


# better_profanity matches whole words only, so plurals and feminine forms must be in the list
# ("Putos" was published as a comment while "puto" was blocked).
@pytest.mark.parametrize("text", [
    "Unidad llena: Putos",
    "PENDEJOS los del camion",
    "Unas pendejas",
    "Son unos cabrones",
    "Choferes culeros",
    "Pinches camiones",
    "Puras mierdas",
    "Ya chingados",
    "Malditos retrasos",
    "Son unos idiotas",
])
def test_profanity_plurals_and_feminine_forms_are_obscene_content(text):
    body = scan(text).json()
    assert body["is_safe"] is False
    assert body["violation_type"] == "OBSCENE_CONTENT"


@pytest.mark.parametrize("text, entity, secret", [
    ("Llamen al 646 123 4567", "PHONE", "646 123 4567"),
    ("mi tel es +52 646 123 4567", "PHONE", "646 123 4567"),
    ("escribe a juan.perez@gmail.com", "EMAIL", "juan.perez@gmail.com"),
    ("tarjeta 4111 1111 1111 1111", "CREDIT_CARD", "4111 1111 1111 1111"),
])
def test_pii_is_blocked_and_redacted(text, entity, secret):
    body = scan(text).json()
    assert body["is_safe"] is False
    assert body["violation_type"] == "DLP_PII_LEAK"
    assert entity in body["detected_terms"]
    # The response is logged by callers, so it must not echo the sensitive value back.
    assert secret not in body["anonymized_text"]
    assert all(secret not in term for term in body["detected_terms"])


def test_datafog_failure_is_503_so_the_backend_applies_its_fallback(monkeypatch):
    def boom(*args, **kwargs):
        raise RuntimeError("engine down")

    monkeypatch.setattr(main.datafog, "scan", boom)
    response = scan("Llamen al 646 123 4567")
    assert response.status_code == 503


def test_export_anonymizer_redacts_email_and_phone(tmp_path):
    src = tmp_path / "in.csv"
    dest = tmp_path / "out.csv"
    with open(src, "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["id_reporte_ruta", "email", "descripcion"])
        w.writerow([1, "juan.perez@cetys.mx", "Contactarme al 646 123 4567"])

    export_anonymizer.anonymize_csv_export(str(src), str(dest))

    with open(dest, encoding="utf-8") as f:
        row = next(csv.DictReader(f))
    assert "juan.perez@cetys.mx" not in row["email"]
    assert "646 123 4567" not in row["descripcion"]
