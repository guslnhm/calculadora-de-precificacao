# Robô do Portal do iFood (serviço com cron no Railway). Instala o Chromium do Playwright e as bibliotecas do
# sistema na própria imagem (a versão do navegador acompanha a do pacote em requirements.txt).
FROM python:3.12-slim
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt \
    && python -m playwright install --with-deps chromium \
    && rm -rf /var/lib/apt/lists/*
COPY robo ./robo
COPY coletar.py .
CMD ["python", "coletar.py"]
