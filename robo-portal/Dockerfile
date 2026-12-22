# Robô do Portal do iFood (serviço com cron no Railway). Imagem oficial do Playwright, com o Chromium e as
# bibliotecas do sistema já instaladas.
FROM mcr.microsoft.com/playwright/python:v1.49.1-noble
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY robo ./robo
COPY coletar.py .
CMD ["python", "coletar.py"]
