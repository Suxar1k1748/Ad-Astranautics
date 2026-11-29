package com.ad_astranautics.core.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.ad_astranautics.core.config.Config;
import java.util.SplittableRandom;

public class RealStarCatalog {

    private static VertexBuffer starBuffer;

    private record Star(String name, double ra, double dec, double mag, int r, int g, int b) {}

    // RA в часах от 0 до 24, Dec в градусах от -90 до +90, затем величина mag и rgb
    private static final Star[] CATALOG = {
        new Star("Dubhe", 11.062, 56.38, 1.79, 255, 195, 120),
        new Star("Merak", 11.031, 56.38, 2.37, 250, 252, 255),
        new Star("Phecda", 11.897, 53.69, 2.44, 250, 252, 255),
        new Star("Megrez", 12.257, 57.03, 3.31, 245, 248, 255),
        new Star("Alioth", 12.900, 55.96, 1.77, 250, 252, 255),
        new Star("Mizar", 13.399, 54.92, 2.23, 250, 252, 255),
        new Star("Alcor", 13.419, 54.99, 3.99, 240, 245, 255),
        new Star("Alkaid", 13.792, 49.31, 1.86, 200, 225, 255),
        new Star("Muscida", 8.504, 60.72, 3.35, 255, 195, 120),
        new Star("Talitha", 8.986, 48.04, 3.12, 248, 250, 255),
        new Star("Tania Borealis", 10.284, 42.91, 3.45, 250, 252, 255),
        new Star("Tania Australis", 10.373, 41.50, 3.06, 255, 185, 110),
        new Star("Alula Borealis", 11.309, 33.09, 3.49, 255, 190, 115),
        new Star("Alula Australis", 11.304, 31.53, 3.79, 255, 245, 210),

        new Star("Polaris", 2.530, 89.26, 1.98, 255, 250, 225),
        new Star("Kochab", 14.845, 74.16, 2.08, 255, 185, 110),
        new Star("Pherkad", 15.346, 71.83, 3.05, 248, 250, 255),
        new Star("Yildun", 17.537, 86.59, 4.35, 245, 248, 255),
        new Star("Urodelus", 16.766, 82.04, 4.21, 255, 240, 195),
        new Star("Ahfa", 15.735, 77.79, 4.29, 245, 248, 255),
        new Star("Anwar", 16.290, 75.75, 4.95, 255, 252, 225),

        new Star("Schedar", 0.675, 56.54, 2.24, 255, 195, 120),
        new Star("Caph", 0.153, 59.15, 2.28, 255, 252, 230),
        new Star("Gamma Cas", 0.945, 60.72, 2.15, 185, 215, 255),
        new Star("Ruchbah", 1.428, 60.23, 2.68, 250, 252, 255),
        new Star("Segin", 1.902, 63.67, 3.35, 200, 225, 255),
        new Star("Achird", 0.818, 57.82, 3.44, 255, 242, 200),

        new Star("Alderamin", 21.309, 62.58, 2.45, 250, 252, 255),
        new Star("Alfirk", 21.479, 70.56, 3.23, 195, 220, 255),
        new Star("Errai", 23.654, 77.63, 3.21, 255, 195, 120),
        new Star("Kurhah", 22.064, 58.42, 3.43, 250, 252, 255),
        new Star("Mu Cephei", 21.726, 58.78, 4.08, 255, 100, 50),

        new Star("Thuban", 14.073, 64.38, 3.67, 248, 250, 255),
        new Star("Rastaban", 17.507, 52.30, 2.79, 255, 245, 210),
        new Star("Eltanin", 17.943, 51.49, 2.24, 255, 185, 105),
        new Star("Altais", 19.209, 67.66, 3.07, 255, 245, 215),
        new Star("Aldhibah", 17.147, 65.71, 3.17, 200, 225, 255),
        new Star("Edasich", 15.415, 58.97, 3.29, 255, 190, 115),
        new Star("Gianfar", 11.524, 69.33, 3.85, 255, 150, 90),

        new Star("Betelgeuse", 5.919, 7.41, 0.50, 255, 125, 75),
        new Star("Rigel", 5.242, -8.20, 0.13, 185, 215, 255),
        new Star("Bellatrix", 5.419, 6.35, 1.64, 195, 220, 255),
        new Star("Mintaka", 5.533, -0.30, 2.23, 180, 210, 255),
        new Star("Alnilam", 5.604, -1.20, 1.69, 180, 210, 255),
        new Star("Alnitak", 5.679, -1.94, 1.77, 180, 210, 255),
        new Star("Saiph", 5.796, -9.67, 2.07, 185, 215, 255),
        new Star("Meissa", 5.585, 9.93, 3.39, 175, 205, 255),
        new Star("Hatysa", 5.590, -5.91, 2.75, 180, 210, 255),
        new Star("Tabit", 4.831, 6.96, 3.16, 255, 252, 230),
        new Star("Thabit", 5.093, -2.40, 3.35, 200, 225, 255),

        new Star("Sirius", 6.752, -16.72, -1.46, 235, 248, 255),
        new Star("Adhara", 6.977, -28.97, 1.50, 190, 220, 255),
        new Star("Wezen", 7.140, -26.39, 1.83, 255, 248, 210),
        new Star("Murzim", 6.378, -17.96, 1.98, 185, 215, 255),
        new Star("Aludra", 7.401, -29.30, 2.45, 195, 220, 255),
        new Star("Furud", 6.339, -30.06, 3.02, 190, 220, 255),
        new Star("Muliphein", 7.063, -15.63, 4.11, 195, 220, 255),
        new Star("Procyon", 7.653, 5.22, 0.38, 255, 252, 230),
        new Star("Gomeisa", 7.453, 8.29, 2.89, 200, 225, 255),

        new Star("Aldebaran", 4.599, 16.51, 0.85, 255, 175, 100),
        new Star("Elnath", 5.438, 28.61, 1.65, 200, 225, 255),
        new Star("Tianguan", 5.627, 21.14, 3.01, 190, 218, 255),
        new Star("Ain", 4.477, 15.96, 3.53, 255, 195, 120),
        new Star("Alcyone", 3.790, 24.11, 2.87, 195, 220, 255),
        new Star("Atlas", 3.820, 24.05, 3.63, 195, 220, 255),
        new Star("Electra", 3.748, 24.11, 3.72, 190, 218, 255),
        new Star("Maia", 3.763, 24.37, 3.87, 195, 220, 255),
        new Star("Merope", 3.772, 23.95, 4.14, 190, 218, 255),
        new Star("Taygeta", 3.755, 24.47, 4.30, 190, 218, 255),
        new Star("Pleione", 3.821, 24.14, 5.05, 195, 220, 255),
        new Star("Celaeno", 3.794, 24.29, 5.45, 190, 218, 255),

        new Star("Pollux", 7.755, 28.03, 1.14, 255, 195, 120),
        new Star("Castor", 7.577, 31.89, 1.58, 250, 252, 255),
        new Star("Alhena", 6.629, 16.40, 1.93, 250, 252, 255),
        new Star("Wasat", 7.335, 21.98, 3.53, 255, 252, 230),
        new Star("Mebsuta", 6.732, 25.13, 3.06, 255, 245, 210),
        new Star("Mekbuda", 7.068, 20.57, 4.01, 255, 235, 185),
        new Star("Tejat Prior", 6.248, 22.51, 3.31, 255, 130, 80),
        new Star("Capella", 5.278, 46.00, 0.08, 255, 238, 190),
        new Star("Menkalinan", 5.992, 44.95, 1.90, 250, 252, 255),
        new Star("Mahasim", 5.994, 37.21, 2.65, 248, 250, 255),
        new Star("Hassaleh", 4.949, 33.17, 2.69, 255, 185, 110),
        new Star("Almaaz", 5.033, 43.82, 2.99, 250, 252, 255),
        new Star("Haedus", 5.111, 41.23, 3.17, 195, 220, 255),

        new Star("Arcturus", 14.261, 19.18, -0.05, 255, 180, 100),
        new Star("Nekkar", 15.032, 40.39, 3.49, 255, 245, 210),
        new Star("Seginus", 14.534, 38.31, 3.04, 250, 252, 255),
        new Star("Izar", 14.750, 27.07, 2.35, 255, 190, 115),
        new Star("Muphrid", 13.911, 18.40, 2.68, 255, 240, 195),
        new Star("Alkalurops", 15.409, 37.37, 4.31, 255, 252, 235),
        new Star("Alphecca", 15.578, 26.71, 2.22, 248, 250, 255),
        new Star("Nusakan", 15.464, 29.11, 3.66, 255, 252, 230),

        new Star("Vega", 18.616, 38.78, 0.03, 242, 248, 255),
        new Star("Sheliak", 18.835, 33.36, 3.52, 200, 225, 255),
        new Star("Sulafat", 18.982, 32.69, 3.25, 210, 230, 255),
        new Star("Deneb", 20.691, 45.28, 1.25, 250, 252, 255),
        new Star("Sadr", 20.373, 40.26, 2.23, 255, 248, 215),
        new Star("Gienah Cyg", 20.770, 33.97, 2.48, 255, 195, 120),
        new Star("Albireo", 19.512, 27.96, 3.05, 255, 185, 90),
        new Star("Delta Cyg", 19.749, 45.13, 2.86, 210, 230, 255),
        new Star("Rukh", 19.606, 45.13, 4.23, 250, 252, 255),
        new Star("Altair", 19.846, 8.87, 0.77, 255, 252, 240),
        new Star("Tarazed", 19.771, 10.61, 2.72, 255, 185, 110),
        new Star("Alshain", 19.922, 6.41, 3.71, 255, 235, 185),
        new Star("Okab", 19.088, -4.08, 2.99, 250, 252, 255),

        new Star("Regulus", 10.140, 11.97, 1.36, 200, 225, 255),
        new Star("Algieba", 10.333, 19.84, 2.01, 255, 195, 120),
        new Star("Denebola", 11.818, 14.57, 2.14, 250, 252, 255),
        new Star("Zosma", 11.235, 20.52, 2.56, 250, 252, 255),
        new Star("Adhafera", 10.279, 23.42, 3.44, 255, 252, 230),
        new Star("Chertan", 11.237, 15.43, 3.33, 250, 252, 255),
        new Star("Rasalas", 9.882, 26.00, 3.88, 255, 185, 110),
        new Star("Spica", 13.420, -11.16, 0.98, 185, 215, 255),
        new Star("Porrima", 12.694, -1.45, 2.74, 255, 252, 230),
        new Star("Vindemiatrix", 13.036, 10.96, 2.85, 255, 235, 185),
        new Star("Heze", 13.582, -0.60, 3.38, 250, 252, 255),
        new Star("Zaniah", 12.332, -0.67, 3.89, 250, 252, 255),

        new Star("Antares", 16.490, -26.43, 1.06, 255, 115, 65),
        new Star("Shaula", 17.560, -37.10, 1.62, 190, 220, 255),
        new Star("Sargas", 17.622, -43.00, 1.86, 255, 252, 230),
        new Star("Dschubba", 16.006, -22.62, 2.29, 180, 210, 255),
        new Star("Wei", 16.837, -34.29, 2.29, 255, 185, 110),
        new Star("Graffias", 16.091, -19.80, 2.56, 185, 215, 255),
        new Star("Alniyat", 16.353, -28.22, 2.89, 185, 215, 255),
        new Star("Lesath", 17.513, -37.30, 2.69, 195, 220, 255),
        new Star("Kaus Australis", 18.403, -34.39, 1.79, 210, 230, 255),
        new Star("Nunki", 18.921, -26.30, 2.05, 195, 220, 255),
        new Star("Ascella", 19.044, -29.88, 2.60, 250, 252, 255),
        new Star("Kaus Media", 18.349, -29.83, 2.72, 255, 185, 110),
        new Star("Kaus Borealis", 18.466, -25.42, 2.82, 255, 190, 115),
        new Star("Alnasl", 18.096, -29.83, 2.98, 255, 190, 115),
        new Star("Polis", 18.283, -21.06, 3.84, 190, 220, 255),

        new Star("Alpheratz", 0.139, 29.09, 2.07, 200, 225, 255),
        new Star("Mirach", 1.162, 35.62, 2.07, 255, 140, 90),
        new Star("Almach", 2.065, 42.33, 2.10, 255, 185, 110),
        new Star("Markab", 23.079, 15.21, 2.49, 210, 230, 255),
        new Star("Scheat", 23.063, 28.08, 2.44, 255, 130, 80),
        new Star("Algenib", 0.221, 15.18, 2.84, 190, 220, 255),
        new Star("Enif", 21.736, 9.87, 2.38, 255, 185, 110),
        new Star("Homam", 22.697, 10.83, 3.41, 210, 230, 255),
        new Star("Matar", 22.717, 30.22, 2.93, 255, 245, 210),

        new Star("Mirfak", 3.405, 49.86, 1.79, 255, 252, 225),
        new Star("Algol", 3.136, 40.96, 2.09, 200, 225, 255),
        new Star("Atik", 3.716, 31.88, 3.84, 190, 218, 255),
        new Star("Hamal", 2.119, 23.46, 2.01, 255, 185, 110),
        new Star("Sheratan", 1.911, 20.81, 2.64, 250, 252, 255),
        new Star("Mesarthim", 1.892, 19.30, 3.88, 250, 252, 255),

        new Star("Kornephoros", 16.503, 21.49, 2.78, 255, 245, 210),
        new Star("Rasalgethi", 17.245, 14.39, 3.48, 255, 125, 75),
        new Star("Sarin", 17.251, 24.84, 3.12, 250, 252, 255),
        new Star("Rutilicus", 16.719, 38.92, 2.81, 255, 245, 210),
        new Star("Rasalhague", 17.582, 12.56, 2.08, 250, 252, 255),
        new Star("Sabik", 17.173, -15.72, 2.43, 250, 252, 255),
        new Star("Cebalrai", 17.724, 4.57, 2.76, 255, 190, 115),
        new Star("Yed Prior", 16.237, -3.69, 2.73, 255, 150, 90),
        new Star("Yed Posterior", 16.305, -4.69, 3.23, 255, 190, 115),
        new Star("Unukalhai", 15.738, 6.43, 2.63, 255, 185, 110),
        new Star("Alya", 18.936, 4.48, 4.62, 250, 252, 255),

        new Star("Canopus", 6.399, -52.70, -0.74, 255, 252, 240),
        new Star("Alpha Centauri", 14.660, -60.83, -0.27, 255, 238, 190),
        new Star("Hadar", 14.064, -60.37, 0.61, 185, 215, 255),
        new Star("Acrux", 12.443, -63.10, 0.77, 180, 210, 255),
        new Star("Mimosa", 12.795, -59.69, 1.25, 180, 210, 255),
        new Star("Gacrux", 12.519, -57.11, 1.64, 255, 120, 70),
        new Star("Imai", 12.251, -58.75, 2.79, 190, 220, 255),
        new Star("Ginan", 12.353, -64.11, 3.59, 255, 185, 110),
        new Star("Menkent", 14.111, -36.37, 2.06, 255, 190, 115),
        new Star("Achernar", 1.629, -57.24, 0.45, 190, 218, 255),
        new Star("Fomalhaut", 22.961, -29.62, 1.17, 250, 252, 255),
        new Star("Peacock", 20.427, -56.74, 1.94, 195, 220, 255),
        new Star("Atria", 16.811, -69.03, 1.91, 255, 185, 110),
        new Star("Avior", 8.375, -59.51, 1.86, 255, 185, 110),
        new Star("Miaplacidus", 9.222, -69.72, 1.67, 250, 252, 255),
        new Star("Alsephina", 8.746, -54.72, 1.93, 250, 252, 255),
        new Star("Suhail", 9.133, -43.43, 2.23, 255, 185, 110),
        new Star("Aspidiske", 9.284, -70.04, 2.21, 255, 245, 210),
        new Star("Cursa", 5.131, -5.09, 2.78, 250, 252, 255),
        new Star("Zaurak", 3.967, -13.51, 2.97, 255, 130, 80),
        new Star("Acamar", 2.971, -40.30, 3.24, 250, 252, 255),

        new Star("Diphda", 0.726, -17.99, 2.04, 255, 195, 120),
        new Star("Menkar", 3.038, 4.09, 2.54, 255, 135, 85),
        new Star("Sadalmelik", 22.097, -0.32, 2.95, 255, 245, 210),
        new Star("Sadalsuud", 21.526, -5.57, 2.90, 255, 245, 210),
        new Star("Skat", 22.910, -15.82, 3.27, 250, 252, 255),
        new Star("Alrisha", 2.034, 2.76, 3.82, 248, 250, 255),
        new Star("Deneb Algedi", 21.784, -16.13, 2.85, 255, 252, 230),
        new Star("Dabih", 20.350, -14.78, 3.05, 255, 240, 195),
        new Star("Zubeneschamali", 15.283, -9.38, 2.61, 200, 235, 255),
        new Star("Zubenelgenubi", 14.848, -16.04, 2.75, 255, 252, 230),
        new Star("Acubens", 8.972, 11.86, 4.26, 250, 252, 255),
        new Star("Asellus Australis", 8.744, 18.15, 3.94, 255, 195, 120),
        new Star("Praesepe", 8.667, 19.67, 3.10, 210, 230, 255)
    };

    private static int builtStarCount = -1;

    public static VertexBuffer getOrBuildStarBuffer() {
        int desiredTotal = Math.max(CATALOG.length, Config.getStarCount());
        if (starBuffer != null && builtStarCount == desiredTotal) {
            return starBuffer;
        }
        buildStarBuffer(desiredTotal);
        return starBuffer;
    }

    private static void buildStarBuffer(int totalStars) {
        if (starBuffer != null) {
            starBuffer.close();
        }
        starBuffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        builtStarCount = totalStars;

        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder builder = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);

        for (Star star : CATALOG) {
            addStar(builder, star.ra, star.dec, star.mag, star.r, star.g, star.b);
        }

        int bgCount = Math.max(0, totalStars - CATALOG.length);
        if (bgCount > 0) {
            addDeepBackgroundStars(builder, bgCount);
        }

        MeshData meshData = builder.buildOrThrow();
        starBuffer.bind();
        starBuffer.upload(meshData);
        VertexBuffer.unbind();
    }

    private static void addDeepBackgroundStars(BufferBuilder builder, int bgCount) {
        // базис галактической плоскости J2000 должен точно совпадать с space_nebula.fsh
        double gpX = -0.8675, gpY = 0.4560, gpZ = -0.1980;
        double gpLen = Math.sqrt(gpX * gpX + gpY * gpY + gpZ * gpZ);
        gpX /= gpLen; gpY /= gpLen; gpZ /= gpLen;

        double gcX = -0.0550, gcY = -0.4850, gcZ = -0.8730;
        double proj = gcX * gpX + gcY * gpY + gcZ * gpZ;
        gcX -= proj * gpX; gcY -= proj * gpY; gcZ -= proj * gpZ;
        double gcLen = Math.sqrt(gcX * gcX + gcY * gcY + gcZ * gcZ);
        gcX /= gcLen; gcY /= gcLen; gcZ /= gcLen;

        double geX = gpY * gcZ - gpZ * gcY;
        double geY = gpZ * gcX - gpX * gcZ;
        double geZ = gpX * gcY - gpY * gcX;

        SplittableRandom rng = new SplittableRandom(0x57A2CAFE77L);

        for (int i = 0; i < bgCount; i++) {
            double x, y, z;
            boolean inGalacticPlane = (i % 12) < 5;
            if (inGalacticPlane) {
                double lon = rng.nextDouble() * Math.PI * 2.0;
                if (rng.nextDouble() < 0.35) {
                    lon = (rng.nextGaussian() * 0.85);
                }
                double latSin = Math.max(-0.92, Math.min(0.92, rng.nextGaussian() * 0.17));
                double latCos = Math.sqrt(1.0 - latSin * latSin);
                double u = Math.cos(lon) * latCos;
                double v = Math.sin(lon) * latCos;
                x = u * gcX + v * geX + latSin * gpX;
                y = u * gcY + v * geY + latSin * gpY;
                z = u * gcZ + v * geZ + latSin * gpZ;
            } else {
                double u = rng.nextDouble() * 2.0 - 1.0;
                double phi = rng.nextDouble() * Math.PI * 2.0;
                double rad = Math.sqrt(Math.max(0.0, 1.0 - u * u));
                x = rad * Math.cos(phi);
                y = u;
                z = rad * Math.sin(phi);
            }

            double bSample = Math.pow(rng.nextDouble(), 2.25);
            double size = 0.044 + bSample * 0.072;
            int alpha = (int) (42 + bSample * 116);
            if (inGalacticPlane) {
                alpha = Math.min(180, (int) (alpha * 1.12));
            }

            // цвета распределены по спектральным классам O-B-A-F-G-K-M
            double tempPick = rng.nextDouble();
            int r, g, b;
            if (tempPick < 0.11) {
                r = 162 + rng.nextInt(32);
                g = 200 + rng.nextInt(26);
                b = 255;
            } else if (tempPick < 0.33) {
                r = 226 + rng.nextInt(20);
                g = 239 + rng.nextInt(14);
                b = 255;
            } else if (tempPick < 0.67) {
                r = 255;
                g = 242 + rng.nextInt(12);
                b = 216 + rng.nextInt(26);
            } else if (tempPick < 0.89) {
                r = 255;
                g = 190 + rng.nextInt(32);
                b = 122 + rng.nextInt(40);
            } else {
                r = 255;
                g = 138 + rng.nextInt(34);
                b = 88 + rng.nextInt(32);
            }

            addBillboardQuad(builder, x, y, z, 100.0, size, r, g, b, alpha);
        }
    }

    private static void addStar(BufferBuilder builder, double raHours, double decDeg, double mag, int r, int g, int b) {
        double raRad = raHours * (Math.PI / 12.0);
        double decRad = Math.toRadians(decDeg);

        double cosDec = Math.cos(decRad);
        double x = cosDec * Math.cos(raRad);
        double y = Math.sin(decRad);
        double z = cosDec * Math.sin(raRad);

        addVectorStar(builder, x, y, z, mag, r, g, b);
    }

    private static void addVectorStar(BufferBuilder builder, double x, double y, double z, double mag, int r, int g, int b) {
        double len = Math.sqrt(x * x + y * y + z * z);
        if (len > 0.0001) {
            x /= len; y /= len; z /= len;
        }

        double size = Math.max(0.12, 0.22 * Math.pow(10.0, -0.09 * Math.max(mag, -1.5)));
        int alpha = (int) Math.min(255, Math.max(160, 255.0 - (mag + 1.5) * 14.0));

        addBillboardQuad(builder, x, y, z, 100.0, size, r, g, b, alpha);
    }

    private static void addBillboardQuad(BufferBuilder builder, double dx, double dy, double dz, double dist, double size, int r, int g, int b, int a) {
        double px = dx * dist;
        double py = dy * dist;
        double pz = dz * dist;

        // у полюсов меняем опорный up на X, чтобы базис не выродился
        double upX = 0.0, upY = 1.0, upZ = 0.0;
        if (Math.abs(dy) > 0.95) {
            upX = 1.0; upY = 0.0; upZ = 0.0;
        }

        double ux = upY * dz - upZ * dy;
        double uy = upZ * dx - upX * dz;
        double uz = upX * dy - upY * dx;
        double uLen = Math.sqrt(ux * ux + uy * uy + uz * uz);
        if (uLen > 0.0001) {
            ux /= uLen; uy /= uLen; uz /= uLen;
        }

        double vx = dy * uz - dz * uy;
        double vy = dz * ux - dx * uz;
        double vz = dx * uy - dy * ux;
        double vLen = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (vLen > 0.0001) {
            vx /= vLen; vy /= vLen; vz /= vLen;
        }

        double sx = ux * size;
        double sy = uy * size;
        double sz = uz * size;

        double tx = vx * size;
        double ty = vy * size;
        double tz = vz * size;

        builder.addVertex((float)(px - sx - tx), (float)(py - sy - ty), (float)(pz - sz - tz)).setUv(0.0f, 0.0f).setColor(r, g, b, a);
        builder.addVertex((float)(px + sx - tx), (float)(py + sy - ty), (float)(pz + sz - tz)).setUv(1.0f, 0.0f).setColor(r, g, b, a);
        builder.addVertex((float)(px + sx + tx), (float)(py + sy + ty), (float)(pz + sz + tz)).setUv(1.0f, 1.0f).setColor(r, g, b, a);
        builder.addVertex((float)(px - sx + tx), (float)(py - sy + ty), (float)(pz - sz + tz)).setUv(0.0f, 1.0f).setColor(r, g, b, a);
    }

    public static void releaseBuffer() {
        if (starBuffer != null) {
            starBuffer.close();
            starBuffer = null;
        }
        builtStarCount = -1;
    }
}
