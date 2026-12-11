# Sonara EQ reference

The user supplied `Sonara.apk` (`com.sonara.app`) as the reference. Its SHA-256 is
`9d4509661c51c12e1e0e5e04f8b50dad90842e8e25fc33619e6a99c88051f021`.

The APK DEX initializer `LT2/a;.<clinit>` stores the following ten-band graphic
presets. `LH2/d;.<clinit>` supplies their frequencies:
31, 62, 125, 250, 500, 1000, 2000, 4000, 8000 and 16000 Hz.

| Preset | Gains in dB, low to high |
| --- | --- |
| Sub Bass | 9.4, 8.5, 4.5, 1.5, 0, 0, 0, 0, 0, 0 |
| Bass Heavy | 7, 6, 5, 3, 1, 0, -1, -1, 0, 0 |
| Hardstyle | 6.6, 12, 0.6, -12, 0.3, 6.5, -1.1, -4.5, -7.7, -10 |

Sonara's `LH2/d;.b` applies the curve through Android `DynamicsProcessing.EqBand`;
`LH2/e;.b` uses Android `Equalizer` as fallback. LastWave already has its own
native graphic EQ plus the same Android fallback families. It samples these
reference values in logarithmic frequency space onto its 15 ISO bands; values
outside the reference range use the nearest endpoint. This is a curve adaptation,
not a claim that different filter layouts produce identical acoustic responses.
The supported graphic gain range is ±12 dB across storage, UI and DSP. Existing
automatic boost headroom and peak protection remain active.

Only these numerical curve values and observable audio API behavior were used;
no reference implementation code, branding or assets were copied. The APK did not
identify a public source repository for the application; its GitHub links point
to a separate `omersusin/sonara-models` data repository.
