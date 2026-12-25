# PureBit

Android के लिए साउंड इंजन और म्यूज़िक प्लेयर।

- **आवाज़:** पूरे फ़ोन की आवाज़ सँवारता है (DynamicsProcessing, 64 बैंड)। हर ईयरफ़ोन की अपनी प्रोफ़ाइल, कान से A/B ट्यूनिंग, बस मोड, 10 बैंड EQ।
- **गाने:** फ़ोन के गाने 64-bit ट्यूनिंग और 32-bit float आउटपुट के साथ। Android 14+ पर USB ईयरफ़ोन से फ़ाइल वाला sample rate माँगता है।
- **रेडियो:** Radio Paradise की चार FLAC स्ट्रीम।

APK `build-output` branch में `PureBit.apk` नाम से बनती है।

आभार: ईयरफ़ोन का नाप [AutoEq](https://github.com/jaakkopasanen/AutoEq) से, बोल [LRCLIB](https://lrclib.net) से, आइकन [Material Design Icons](https://pictogrammers.com) से, फ़ॉन्ट Anek Devanagari (OFL)।

`signing/purebit.jks` सबको दिखने वाली key है। यह सिर्फ़ इसलिए है कि नई APK पुरानी के ऊपर चढ़ जाए, असली होने का सबूत नहीं।
