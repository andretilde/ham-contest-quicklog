package io.github.andretilde.hamcontestquicklog;

record AdifBand(String name, long low, long high) {
    // ADIF 3.1.8 Band Enumeration, converted from MHz to integer Hz.
    private static final AdifBand[] BANDS = {
            new AdifBand("2190m", 135_700, 137_800),
            new AdifBand("630m", 472_000, 479_000),
            new AdifBand("560m", 501_000, 504_000),
            new AdifBand("160m", 1_800_000, 2_000_000),
            new AdifBand("80m", 3_500_000, 4_000_000),
            new AdifBand("60m", 5_060_000, 5_450_000),
            new AdifBand("40m", 7_000_000, 7_300_000),
            new AdifBand("30m", 10_100_000, 10_150_000),
            new AdifBand("20m", 14_000_000, 14_350_000),
            new AdifBand("17m", 18_068_000, 18_168_000),
            new AdifBand("15m", 21_000_000, 21_450_000),
            new AdifBand("12m", 24_890_000, 24_990_000),
            new AdifBand("10m", 28_000_000, 29_700_000),
            new AdifBand("8m", 40_000_000, 45_000_000),
            new AdifBand("6m", 50_000_000, 54_000_000),
            new AdifBand("5m", 54_000_001, 69_900_000),
            new AdifBand("4m", 70_000_000, 71_000_000),
            new AdifBand("2m", 144_000_000, 148_000_000),
            new AdifBand("1.25m", 222_000_000, 225_000_000),
            new AdifBand("70cm", 420_000_000, 450_000_000),
            new AdifBand("33cm", 902_000_000, 928_000_000),
            new AdifBand("23cm", 1_240_000_000, 1_300_000_000),
            new AdifBand("13cm", 2_300_000_000L, 2_450_000_000L),
            new AdifBand("9cm", 3_300_000_000L, 3_500_000_000L),
            new AdifBand("6cm", 5_650_000_000L, 5_925_000_000L),
            new AdifBand("3cm", 10_000_000_000L, 10_500_000_000L),
            new AdifBand("1.25cm", 24_000_000_000L, 24_250_000_000L),
            new AdifBand("6mm", 47_000_000_000L, 47_200_000_000L),
            new AdifBand("4mm", 75_500_000_000L, 81_000_000_000L),
            new AdifBand("2.5mm", 119_980_000_000L, 123_000_000_000L),
            new AdifBand("2mm", 134_000_000_000L, 149_000_000_000L),
            new AdifBand("1mm", 241_000_000_000L, 250_000_000_000L),
            new AdifBand("submm", 300_000_000_000L, 7_500_000_000_000L)
    };

    static String forFrequency(long hz) {
        for (AdifBand band : BANDS) {
            if (hz >= band.low() && hz <= band.high()) return band.name();
        }
        throw new IllegalArgumentException("Enter a frequency within an ADIF amateur band.");
    }
}
