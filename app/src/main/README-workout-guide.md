# Иллюстрации Workout Guide

Авторы исходных рисунков — Everkinetic и Bryl Lim. Источник — [Workout Guide](https://github.com/bryllim/workout-guide/tree/aac599224bb9780305239607ef98540b7e0ce389). Происхождение оригиналов описано в [атрибуции проекта](https://github.com/bryllim/workout-guide/blob/aac599224bb9780305239607ef98540b7e0ce389/ATTRIBUTION.md).

Исходные рисунки и адаптированные `wg_*.xml` в `res/drawable/` и `wg_*.webp` в `res/drawable-nodpi/` распространяются на условиях [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). [Лицензия рисунков Workout Guide](https://github.com/bryllim/workout-guide/blob/aac599224bb9780305239607ef98540b7e0ce389/LICENSE-ASSETS).

Для каждого уникального упражнения-источника взят `packages/workout-guide/assets/<slug>/frame-1.svg`. При конвертации в VectorDrawable один белый контур перенесён в `android:pathData` с сохранением viewport 512 × 512 и правила заливки `evenOdd`. Размер в приложении — 40 dp, цвет контура задаёт тема. Для истории используются 75 векторов и 5 растровых ресурсов для 81 упражнения. Два варианта подъёма на бицепс используют общий `wg_bicep_curl.xml`.

В кадрах `hip-abduction-machine`, `machine-shoulder-press`, `pec-deck` и `wide-grip-lat-pulldown` длина контура превышает 32 767 байт. AAPT2 подставляет `STRING_TOO_LARGE` вместо такого контура. Эти SVG отрисованы в Chromium при исходных 512 × 512 пикселях и сохранены в прозрачный lossless WebP. После декодирования WebP все RGBA-пиксели совпадают с растром исходного SVG.

Для «Отведения ноги назад в кроссовере» взяты два кадра [Cable Kickback](https://bryllim.github.io/workout-guide/exercises/cable-kickback/). Оба SVG отрисованы в Chromium при исходных 512 × 512 пикселях. Контур тонирован в `#76889B` для читаемости в обеих темах, прозрачность сохранена. `wg_cable_kickback.webp` (кадр 1) используется в карточке, просмотрщике и истории, `wg_cable_kickback_frame_2.webp` (кадр 2) — в карточке и просмотрщике. Оба файла сохранены в lossless WebP.

## Контрольные суммы исходных SVG (SHA-256)

```
77e4e7b2aac788a69af2fbf63b37ba9f8fbcffddd6986a4f6d5864eb29b93ccb  arnold-press/frame-1.svg
65d48f0e8791e6a53bbcb8c89406703ba12ac17e7043b9e15072a9aca45e0a30  back-extension/frame-1.svg
83c883bca332edf8f30b8283245d7db131310804483c82a9bf66ae5d6bca7f4e  barbell-row/frame-1.svg
8d2e44a4623545d6de7318bd7e9e61ca6c70b79847ef0360973a8ad6ec4a7d27  bench-press/frame-1.svg
d1af040a7d87a0778dbdb18417a877f7bfe0b8c5f3d1333c36739f5e8e4a83d9  bicep-curl/frame-1.svg
a4fcfffb3d8a51946329cb086c345b98d4bd2614dcdf99f04c358bb2361be017  bulgarian-split-squat/frame-1.svg
33fec92d74f97a2bdaa9c55b7de1ccf51cb260d9a8cf9b646b6a36cf35754ff8  cable-crunch/frame-1.svg
ef3c1b0b5bafa4107a06d0aa1ac1f85fe7f703815e48434647e582d1cdca89b3  cable-curl/frame-1.svg
5f875724f82e91a189cec02adc94cf2bc430818882119ca674fe59bf43eb5aa7  cable-fly/frame-1.svg
75443d546ae3d0c5ef96f6d734fe12da0cd48b2d60bf8663222c703facec1754  cable-kickback/frame-1.svg
da9c8b4266a64a222f40ccaba82a5309aa3b457afa5ffa4cef6c36aa57c32ecc  cable-kickback/frame-2.svg
3303803e2b2b5a01496989e7e3cbf75e70c4324ef7e392ed9dbd4bebdbb071b0  cable-lateral-raise/frame-1.svg
7d02dfae8c7ebecb29c533cc5070123b062de4073ad68386fb13e0e3a89c2de7  chest-dip/frame-1.svg
b4eee733b57230566a0407ae737a5435f28758535424eecc87e1cd4e9b010e16  chest-supported-row/frame-1.svg
26cf91b771d937b68d120954e88644aba2c9bf127c16dea4f8ef68cc3d410f5a  chin-up/frame-1.svg
95ea51250bd647838e448664e764a2a141ac081aa186d77d3749f0a50ba176f8  close-grip-bench-press/frame-1.svg
c251fd11bdd8f11f590f2cafe3bea3f48c2f5d8700f656984c007f77ac82989d  close-grip-lat-pulldown/frame-1.svg
3313275bb481cdad3588e613f96215c014e9f75c115be7635a2101a1f74a1fed  concentration-curl/frame-1.svg
7e4a03a575a2e0e68a8c9232242414920285ab5b4159d818f5c228650137788d  crunch/frame-1.svg
79b0f94bd60fad1fdd74590a87b74b5daa321d46902439561c71b64f82168fac  deadlift/frame-1.svg
ec3abca6b3cafddffbcefb9886cc86602edc24be4c79deee534d7afdbbb752a8  decline-dumbbell-press/frame-1.svg
dae0525dda96e7497b839f24ee921d469785942226d23ff95e7f5f767fbd47b1  dip/frame-1.svg
11be05184926c40731c131b8925907253f54229b47bd3dd1ebb406e76f9a52cf  dumbbell-bench-press/frame-1.svg
7306d1d3fd1dfb77900b5c3be75c5858dc1f6133c255110bbb5838c3a9aceae8  dumbbell-fly/frame-1.svg
e6ef38df1abb8b1be80fd6c53abdae0e150668a5b8b142f3f214f7d393ca9d73  dumbbell-shrug/frame-1.svg
a78964ec8b4c47b98cae3530c1ae2c5a39c2f88ec11d33989394eb9e6b4b2b35  ez-bar-curl/frame-1.svg
08a568b9c5f39101cd27fba77fca1e908e7cd91ec2c4879907bd7c58756e3c07  face-pull/frame-1.svg
794cf691e9fabde7dd0772653c625f13538f4e2779f3e2e7f0df7fa367d82a46  front-raise/frame-1.svg
6489534c678d8f8f3b510a26de18b14e2e26c56afa993ab89a864a0d62fb74cb  front-squat/frame-1.svg
f94a73243089f6a472e0fdcca604ae26f940b2dae4216b7280cf0f6867a34c63  goblet-squat/frame-1.svg
d3481c059d553736d1f059f346a3b5821748f3bf9efd284f50fa6e081bf7cf77  good-morning/frame-1.svg
04ed6959b9017a0678910975dd5263d02b3f5446812db1a8f68bf053009a0ad5  hack-squat/frame-1.svg
b1341a8df0d30d4f8d63700a5b879f47994fbd0825346528469c591276ea94d0  hammer-curl/frame-1.svg
bacd358b4beab5001cbbafc1c7d9162fda29fff2a1b26ed69177c3adf749dd28  hanging-leg-raise/frame-1.svg
f5baec20ecd8eec625b8e9f62ff7c0d419d45d879d8741e9ca5f350a1b978b35  hip-abduction-machine/frame-1.svg
b7c3de2af7b28277a4fcea478de3e525fcadcae1b322e8b255d182e40cba3bbd  hip-adduction-machine/frame-1.svg
67afc4108e8e6e523a26fa59c9239346f368cc86d300da49c593de28deaf016e  hip-thrust/frame-1.svg
732b5e42719b4799ec9646122a3ab763a57959e8fcb3ed6020d1ff46ac910516  incline-bench-press/frame-1.svg
d9465094452acbd22b85ede64b0926eed531a9ae582666db7898f683f938c584  incline-cable-fly/frame-1.svg
3ffeec079bf2c02040e9f67ea8580b301e2929d8ce4c6ffc33dbb20118a28844  incline-dumbbell-press/frame-1.svg
51716817454492e555ac9796a030fc985b244c6b2b169e44ec51a9896902c34d  lateral-raise/frame-1.svg
b4d2100d0d610a9812f683cba1b83db9d8114bb8e956830f1c89121ef9a9f848  leg-extension/frame-1.svg
901c793a231b2b4e9920a7f26f00c33f09327ee8157bd850fbaca5c5153d54b3  leg-press/frame-1.svg
c80998d0d80c53b5379ec53f90b3fdea0bf802d1709e7338c0e5fda686ecda9c  lying-leg-curl/frame-1.svg
c5257476d7aa6d71787ec278c9d02a84829f2629311f00066c778df932addf7e  lying-leg-raise/frame-1.svg
f5522f5d953636e5c9382c4b3679bcffd968eea72afe3881ad75d3a028d5fb04  machine-chest-press/frame-1.svg
583ba77512afc42ae7ab010f791249bd00e3c3a5072e6e6df7f3bfdf5215f154  machine-shoulder-press/frame-1.svg
b818e63d8dc40bf3bd1b59aa9fa91fd5c7bdfed99bbb2ac599c4bed328a7de2f  one-arm-dumbbell-row/frame-1.svg
f8f67ba53c56532712b0eab6b4372038d45258a039bf53e641d154807de33922  overhead-press/frame-1.svg
480d6b597787087cec09d25e8ff671615f43a92265009ef8c721ef0ae97a5c45  overhead-tricep-extension/frame-1.svg
c3d1e4ee8abd93c5e5ccbb5de8d7fba788313a303ef3ffc3eaca593328f4020b  pec-deck/frame-1.svg
0f65a842d151f80918e4ee45d1a9f659dd5a82e2d9857c9ad6ae06832a872e94  plank/frame-1.svg
e492da74e9308577525c58a7e0799b0c2f366d2efb5f1dc1fb153031cd74e42d  preacher-curl/frame-1.svg
bacba06517e970acecfeda6cea53c5a54a169ab3229eff4757a7ad40e1db62d0  pull-up/frame-1.svg
52513e555c392c30e2b3f33a4b99cd4308295ca8b9fb843acd566c287f13a316  push-up/frame-1.svg
b4fd1e50ed96c82b171f25ad0147362b99bf23aff5cbb38ffeadf654b0094679  rear-delt-fly/frame-1.svg
75dfa605c953204efc0a6d754d9db78b4ba2c32b9221913227d91a768ace0594  reverse-lunge/frame-1.svg
51ee3fedca4d087fa4e487ae6339d85429a0e089d5611bbefe2be414e74fc2d4  reverse-pec-deck/frame-1.svg
d7fc95623dc527caaaa0528aacc682f42c7c2c42fc4824fc27ad211eff242bc5  romanian-deadlift/frame-1.svg
e3a9eb0b51a258b75753c34ad7268216bf1a4038c05407ae1c7d16c04ef2c095  rope-tricep-pushdown/frame-1.svg
6b8bc1b9b0c54d04879cd421f0c1a1762ff867b24ac6d378dcc67196c7b9d84e  russian-twist/frame-1.svg
98af70dee19466bd47702f311390258a27eb006f2c554262adff14bb3b622a6f  seated-calf-raise/frame-1.svg
78d50c1ac770871a58d7637777f60e9b7fcb0c939415ca4c7e1fdd9919e7536e  seated-dumbbell-press/frame-1.svg
5523521a2db068377790f52b91556a14e7b630bbf66e8e54efa110be57ecaa72  seated-leg-curl/frame-1.svg
c58eccc52903c9ea97544b201bc77996054a1743dd9efba14d5fc102674f1a4f  seated-row/frame-1.svg
a4e8690d7fbbf9ad1d7ce89f4ee413450b13273b787f84d3e2ec7ca5fd6d4b25  shrug/frame-1.svg
cb673fabb0dcaba31b713a9ae84f320195426e05a40dd556c70fc0b87894e485  single-arm-cable-row/frame-1.svg
542bd7378068fc1aee8fcc6481f4b2d2a02b465a98beafb9a1603a36a460e465  skull-crusher/frame-1.svg
836a7961e07b89c77f92c43b253e01855a9afa7d670be13f140eebe1105f9e46  smith-machine-squat/frame-1.svg
3c77a2088edf3271b7f2034154979e1adcdbb2e1c467ad2cc58cedc6e92d98b9  squat/frame-1.svg
7de000c4b9dd9339201df956e74d8d527ae4eceab86a49e5e2a22e0043994320  standing-calf-raise/frame-1.svg
3b0939930d327f874143577128f75d4ed979494bc0c554b6599610e0e4da4449  step-up/frame-1.svg
69edc39ec47ff36e50bd17cc55640ad9ae21297954723d461b67c57d11652deb  straight-arm-pulldown/frame-1.svg
360f8e8c6c584f66cad3689ffdbce04289c1265d403db04b05f89166a77a2bb9  sumo-deadlift/frame-1.svg
f3de3ccb074e10aa2e1b9c7934a5873f89f8b0423d3f99db186aa2f1ea75bb28  t-bar-row/frame-1.svg
e03b3d020744f736b665c9a78b14a25f5c9f98804914e21ff898a4441b6eda95  tricep-kickback/frame-1.svg
db8b6297818d007d3243bd767fa65b478519ac4b1ed7aedc908ea297e36ddcaf  tricep-pushdown/frame-1.svg
302bb0866cd3f5fcb37ca8f31e1169e06400065b83b8331c0571d70e5c631913  upright-row/frame-1.svg
f8824b193196979f7742db392146255abab276c22063e812b3e6db333088e018  walking-lunge/frame-1.svg
80eee58862fc305f357987d147cadaba12613699fffcdb22df13d4816aeba512  wide-grip-lat-pulldown/frame-1.svg
f19588288ed58a99ca0cb98040515c097bb4a850edcb75ccb037907b08b69195  wrist-curl/frame-1.svg
```
