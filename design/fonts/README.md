# Bundled fonts (ADR-7)

Space Grotesk (500, 600) and Inter (400, 500, 600), both under the SIL Open Font License 1.1
(see `OFL-SpaceGrotesk.txt` and `OFL-Inter.txt`). The TTFs in `app/src/main/res/font/` are the
Google Fonts static files (Inter v21, Space Grotesk v22) subset to Latin with fontTools:

```
pyftsubset <font>.ttf --layout-features='*' --output-file=<name>.ttf \
  --unicodes="U+0000-00FF,U+0131,U+0152-0153,U+02BB-02BC,U+02C6,U+02DA,U+02DC,U+2000-206F,U+2074,U+20AC,U+2122,U+2191,U+2193,U+2212,U+2215,U+FEFF,U+FFFD"
```

They are bundled instead of using Downloadable Fonts so the app needs no font provider and no network.
