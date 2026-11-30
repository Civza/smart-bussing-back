import os
from typing import List, Optional
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel
from better_profanity import profanity

try:
    import datafog
    DATAFOG_AVAILABLE = True
except ImportError:
    DATAFOG_AVAILABLE = False

# Solo tipos que exponen a una persona. DATE, ZIP_CODE o PERSON bloquearian comentarios normales
# ("sale el 2026-11-29", "parada 22000") con el motor regex de DataFog.
PII_ENTITY_TYPES = [
    "EMAIL", "PHONE", "CREDIT_CARD", "SSN", "IP_ADDRESS",
    "API_KEY", "BEARER_TOKEN", "JWT", "PRIVATE_KEY", "CREDENTIAL_URI",
]

app = FastAPI(
    title="Smart Bussing DLP & Content Moderation Service",
    description="Microservicio de prevención de fuga de datos (DLP con DataFog Core) y filtro de lenguaje ofensivo para comentarios de rutas.",
    version="1.0.0"
)

# Cargar palabras no permitidas
WORDS_FILE = os.path.join(os.path.dirname(__file__), "banned_words.txt")
if os.path.exists(WORDS_FILE):
    with open(WORDS_FILE, "r", encoding="utf-8") as f:
        custom_words = [line.strip().lower() for line in f if line.strip() and not line.startswith("#")]
        profanity.add_censor_words(custom_words)


class ScanRequest(BaseModel):
    text: str
    user_email: str
    route_id: int


class ScanResponse(BaseModel):
    is_safe: bool
    violation_type: Optional[str] = None
    detected_terms: List[str] = []
    anonymized_text: str


@app.get("/health")
def health_check():
    return {
        "status": "UP",
        "service": "smart-bussing-dlp",
        "datafog_available": DATAFOG_AVAILABLE
    }


@app.post("/api/dlp/scan", response_model=ScanResponse)
def scan_text(request: ScanRequest):
    text = request.text.strip()
    if not text:
        return ScanResponse(is_safe=True, anonymized_text=text)

    # 1. Moderación de Contenido: Detección de Lenguaje Obsceno / Ofensivo
    if profanity.contains_profanity(text):
        censored = profanity.censor(text)
        return ScanResponse(
            is_safe=False,
            violation_type="OBSCENE_CONTENT",
            detected_terms=["Lenguaje ofensivo o inapropiado"],
            anonymized_text=censored
        )

    # 2. DLP con DataFog Core: Detección y Anonimización de PII
    # Evita que usuarios expongan números telefónicos, correos de terceros o tarjetas en reportes públicos
    # Si DataFog falla, 503: DlpValidationService (Spring) aplica entonces su filtro local.
    # Responder "seguro" aqui dejaba pasar telefonos y correos sin revisar.
    if not DATAFOG_AVAILABLE:
        raise HTTPException(status_code=503, detail="DataFog no disponible")
    try:
        findings = datafog.scan(text, entity_types=PII_ENTITY_TYPES).entities
        if findings:
            masked = datafog.redact(text, entity_types=PII_ENTITY_TYPES).redacted_text
            return ScanResponse(
                is_safe=False,
                violation_type="DLP_PII_LEAK",
                # Solo el tipo: el texto detectado es el dato sensible y la respuesta se registra en logs
                detected_terms=sorted({f.type for f in findings}),
                anonymized_text=masked
            )
    except Exception:
        raise HTTPException(status_code=503, detail="Error interno del motor DataFog")

    return ScanResponse(
        is_safe=True,
        violation_type=None,
        detected_terms=[],
        anonymized_text=text
    )
