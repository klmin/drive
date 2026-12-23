# JDK 25 — Rocky 8 저장소에는 java-25-openjdk 가 없어(21 까지) Rocky 9 로 올린다
FROM rockylinux:9.9
ARG VERSION="1.3.0_20260430"
LABEL thinkfree_drive.version="${VERSION}"

# tesseract: 이미지·스캔 PDF 의 글자 읽기(drive.document.ocr). 다른 언어는 tesseract-langpack-* 와 DRIVE_DOCUMENT_OCR_LANGUAGES
RUN dnf -y install nodejs java-25-openjdk-devel procps-ng \
    tesseract tesseract-langpack-kor tesseract-langpack-eng \
 && dnf clean all && rm -rf /var/cache/dnf

WORKDIR /root

COPY ./data/bin/            /root/bin/
COPY ./data/service/   /root/service/
COPY ./docker-entrypoint.sh /docker-entrypoint.sh

RUN chmod +x /docker-entrypoint.sh /root/bin/*.sh

EXPOSE 8080

ENTRYPOINT ["/docker-entrypoint.sh"]
