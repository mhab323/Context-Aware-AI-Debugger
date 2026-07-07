# Image for the Context-Aware AI Debugger backend + portal.
FROM python:3.12-slim

WORKDIR /app

# Install deps first so this layer is cached across code changes.
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

# App code (app.py, db.py, analyzer.py, templates/).
COPY . .

EXPOSE 8080

# Runs the Flask dev server (fine for local use). MONGODB_URI / OPENAI_API_KEY
# come from the environment — see docker-compose.yml.
CMD ["python", "app.py"]
