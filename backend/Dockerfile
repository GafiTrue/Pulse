FROM python:3.12.16-slim-trixie@sha256:5b5fe805d367f8f5a359ded6ab2652b7f9a206453ee6ee789c0045ba6ec15016 AS runtime
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY app/ app/
RUN chmod -R a+rX app/
RUN mkdir -p /var/lib/pulse && chown 65534:65534 /var/lib/pulse
ENV PULSE_REGISTRY_DB=/var/lib/pulse/registry.sqlite
USER 65534:65534
EXPOSE 8000
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000", "--no-access-log"]

FROM runtime AS test
USER root
RUN pip install --no-cache-dir pytest==8.3.5 httpx==0.28.1 pytest-cov==6.1.1 coverage==7.8.0
COPY tests/ tests/
RUN chmod -R a+rX tests/
USER 65534:65534
ENTRYPOINT ["python", "-m", "pytest", "-p", "no:cacheprovider"]
