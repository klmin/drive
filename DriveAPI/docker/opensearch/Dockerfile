# 문서 AI 색인용 OpenSearch — 한국어 형태소 분석기(nori) 포함. 앱은 nori 가 없으면 cjk(bigram)로 떨어진다.
FROM opensearchproject/opensearch:3.3.2
RUN /usr/share/opensearch/bin/opensearch-plugin install --batch analysis-nori
