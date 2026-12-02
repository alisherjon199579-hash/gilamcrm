# Antiradar — 1-bosqich (Android ilova + baza serveri)

## Tarkib
- `android/` — Kotlin ilova: GPS orqali kameraga yaqinlashishni aniqlaydi, o'zbekcha ovozli ogohlantiradi, "Radar qo'shish" tugmasi bor.
- `server/server.py` — baza serveri (faqat Python 3, o'rnatish shart emas).
- `.github/workflows/build.yml` — GitHub'ga yuklansa, APK avtomatik yig'iladi.

## APK olish
1. Papkani GitHub repoga yuklang (`main` branch).
2. Actions bo'limida "Build APK" ishlaydi, natijada `antiradar-apk` artefakti chiqadi.
3. APK ni telefonga o'rnating, GPS ruxsatini bering.

## Serverni ishga tushirish
```
cd server
python3 server.py        # port 8080
```
Keyin `android/app/src/main/java/uz/antiradar/CameraRepo.kt` ichidagi `Config.SERVER_URL` ni
`http://SERVER_IP:8080` qilib qo'ying va APK ni qayta yig'ing.

## Baza to'ldirish
- `android/app/src/main/assets/cameras.json` hozir bo'sh. Haqiqiy joylarni yig'ish: yo'lda ilovani
  yoqib, kamera yonida "Radar qo'shish" tugmasini bosing yoki `/api/report` ga POST qiling.
- 3 ta tasdiq → "confirmed", 3 ta inkor → "removed".

## Eslatma
Kod hali Android qurilmada sinalmagan (faqat server sinalgan). Birinchi yig'ishda xato chiqsa, Actions logini yuboring.
RF qabul qilgich (2-bosqich) bu loyihaga kirmaydi.
