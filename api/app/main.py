from fastapi import FastAPI

from app.routers import ai, events, geocode, health, notify, places, route, voice, weather

app = FastAPI(title="Smart Travel Assistant API", version="0.1.0")

for router in (health, events, places, weather, route, geocode, ai, notify, voice):
    app.include_router(router.router)
