from typing import Literal

from fastapi import FastAPI
from pydantic import BaseModel

app = FastAPI(title="Pulse API", version="0.1.0")


class Health(BaseModel):
    status: Literal["ok"]


@app.get("/health", response_model=Health, tags=["service"])
def health() -> Health:
    """Report that the API process is serving requests."""
    return Health(status="ok")
