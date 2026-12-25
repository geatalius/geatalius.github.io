# 베트남어–한국어 문장 자료: 출처와 이용 조건

문장은 아래 공개 자료에서 모아 정제했습니다. 표 파일의 `출처`·`출처 번호` 열로 원문을 찾을 수 있고, 직접 고친 번역은 `번역 수정` 열에 표시했습니다.

| 출처 | 내용 | 이용 조건 |
|---|---|---|
| [TALPCo](https://github.com/matbahasa/TALPCo) (도쿄외국어대) | 기초 회화·문법 예문 | CC BY 4.0 |
| [Tatoeba](https://tatoeba.org) | 일상 회화. 한국어는 직접 연결 또는 같은 영어 문장을 거쳐 연결 | CC BY 2.0 FR |
| [XNLI](https://github.com/facebookresearch/XNLI) 베트남어 + [KorNLI](https://github.com/kakaobrain/kor-nlu-datasets) 한국어 | 서술문·의견문 | XNLI: CC BY-NC 4.0(**비영리**), KorNLI: CC BY-SA 4.0 |
| [MASSIVE 1.1](https://github.com/alexa/massive) (Amazon) | 요청·질문 표현. 원문에 문장부호가 없어 마침표·물음표와 첫 글자 대문자를 덧붙임 | CC BY 4.0 |
| [FLORES-101](https://github.com/facebookresearch/flores) (Meta) | 백과사전·여행·뉴스 문장 | CC BY-SA 4.0 |
| [NTREX-128](https://github.com/MicrosoftTranslator/NTREX) (Microsoft) | 뉴스 기사 문장 | CC BY-SA 4.0 |
| 자체 작성 | 부적절한 원문을 대체한 문장 5개 | – |

XNLI가 비영리 조건이므로 이 모음 전체를 **상업적으로 쓰지 마세요.**

## 음성
[Supertonic 3](https://huggingface.co/Supertone/supertonic-3) (OpenRAIL-M)로 만든 **합성 음성**입니다. 사람이 녹음한 것이 아닙니다. 베트남어는 0번, 한국어는 5번 목소리이고 형식은 Ogg Opus입니다. 초급(03399번까지)과 한국어는 5단계·속도 1.0, 03400번부터의 베트남어는 발음이 뭉개지는 문장을 줄이려고 10단계·속도 1.1로 만들었습니다.
파일 위치: `audio/vi/001/00123.ogg`, `audio/ko/001/00123.ogg` (폴더는 번호 앞 세 자리).

## 난이도
문장 길이와 단어 빈도로 계산한 순서를 3등분한 것이며 공인 시험 등급이 아닙니다.

## 알아 둘 점
- 여러 언어로 각각 번역된 자료를 짝지은 것이라 직역이 아닌 의역이 섞여 있습니다.
- LASER2 문장 비교 모델로 뜻이 멀어 보이는 짝을 제외했지만, 사람이 전부 검수한 것은 아니어서 어색하거나 틀린 번역이 남아 있을 수 있습니다.
- XNLI 문장은 추론 문제용 예문이어서 내용이 사실과 다르거나 치우친 것도 있습니다.

## 다시 만들기
`tools/` 에 수집·선별·검수·음성합성·내보내기 스크립트가, `android/` 에 앱 소스와 `build.sh` 가 있습니다.
