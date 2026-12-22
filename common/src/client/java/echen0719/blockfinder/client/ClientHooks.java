package echen0719.blockfinder.client;

public final class ClientHooks {
    private static Runnable showHUD;
    private static java.util.function.BooleanSupplier blockScanningDisabled = () -> false;

    private ClientHooks() {}

    public static void setShowHUD(Runnable callback) {
        showHUD = callback;
    }

    public static void setBlockScanningDisabled(java.util.function.BooleanSupplier supplier) {
        blockScanningDisabled = supplier != null ? supplier : () -> false;
    }

    public static boolean isBlockScanningDisabled() {
        return blockScanningDisabled.getAsBoolean();
    }

    public static void showHUD() {
        if (showHUD != null) {
            showHUD.run();
        }
    }
} // is populated by the client classes and then called here