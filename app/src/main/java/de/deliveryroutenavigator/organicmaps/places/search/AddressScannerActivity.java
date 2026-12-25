package de.deliveryroutenavigator.organicmaps.places.search;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraInfo;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.TorchState;
import androidx.camera.mlkit.vision.MlKitAnalyzer;
import androidx.camera.view.CameraController;
import androidx.camera.view.LifecycleCameraController;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.common.PixelConverter;
import de.deliveryroutenavigator.databinding.ActivityAddressScannerBinding;
import de.deliveryroutenavigator.settings.SettingsPreferences;

public class AddressScannerActivity extends AppCompatActivity {

    public static final String EXTRA_SCANNED_ADDRESS = "extra_scanned_address";
    private static final int SCAN_FRAME_CORNER_RADIUS_DP = 16;

    private ActivityAddressScannerBinding binding;
    private final AddressScanStabilizer stabilizer = new AddressScanStabilizer();
    private final ExecutorService cameraExecutor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean extractionInFlight = new AtomicBoolean(false);
    private final int[] previewLocation = new int[2];
    private final int[] scanFrameLocation = new int[2];
    private final int[] scrimLocation = new int[2];
    private final Rect scanFrameRect = new Rect();

    @Nullable
    private LifecycleCameraController cameraController;
    @Nullable
    private TextRecognizer textRecognizer;
    @Nullable
    private MlKitAddressExtractor addressExtractor;
    private SettingsPreferences settingsPreferences;
    private MlKitAddressExtractor.LanguageOption selectedLanguage;
    @Nullable
    private String currentCandidate;
    private boolean cameraStarted;
    private boolean torchEnabled;
    private boolean resultDelivered;
    private boolean permissionRequested;

    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.RequestPermission(),
                    granted -> {
                        if (granted) {
                            hidePermissionOverlay();
                            startCamera();
                        } else {
                            showPermissionOverlay();
                        }
                    });

    @NonNull
    public static Intent createIntent(@NonNull final Context context) {
        return new Intent(context, AddressScannerActivity.class);
    }

    @Nullable
    public static String getScannedAddress(@Nullable final Intent data) {
        if (data == null) {
            return null;
        }
        return data.getStringExtra(EXTRA_SCANNED_ADDRESS);
    }

    @Override
    protected void onCreate(@Nullable final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        final WindowInsetsControllerCompat insetsController =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        insetsController.setAppearanceLightStatusBars(false);
        insetsController.setAppearanceLightNavigationBars(false);

        binding = ActivityAddressScannerBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        settingsPreferences = SettingsPreferences.of(this);
        selectedLanguage = MlKitAddressExtractor.resolveLanguageOption(
                settingsPreferences.getAddressScannerLanguage(),
                Locale.getDefault());
        applyInsets();
        setupControls();
        setupScrimCutoutSync();
        applySelectedLanguage(selectedLanguage);

        if (hasCameraPermission()) {
            startCamera();
        } else {
            permissionRequested = true;
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!cameraStarted && hasCameraPermission()) {
            hidePermissionOverlay();
            startCamera();
        }
    }

    @Override
    protected void onDestroy() {
        if (cameraController != null) {
            cameraController.clearImageAnalysisAnalyzer();
            cameraController.unbind();
        }
        if (textRecognizer != null) {
            textRecognizer.close();
        }
        if (addressExtractor != null) {
            addressExtractor.close();
        }
        cameraExecutor.shutdown();
        super.onDestroy();
    }

    private void applyInsets() {
        final int topBarPaddingLeft = binding.topBar.getPaddingLeft();
        final int topBarPaddingTop = binding.topBar.getPaddingTop();
        final int topBarPaddingRight = binding.topBar.getPaddingRight();
        final int topBarPaddingBottom = binding.topBar.getPaddingBottom();

        final int bottomPaddingLeft = binding.bottomContainer.getPaddingLeft();
        final int bottomPaddingTop = binding.bottomContainer.getPaddingTop();
        final int bottomPaddingRight = binding.bottomContainer.getPaddingRight();
        final int bottomPaddingBottom = binding.bottomContainer.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(binding.scannerRoot, (view, insets) -> {
            final Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            binding.topBar.setPadding(
                    topBarPaddingLeft + systemBars.left,
                    topBarPaddingTop + systemBars.top,
                    topBarPaddingRight + systemBars.right,
                    topBarPaddingBottom);
            binding.bottomContainer.setPadding(
                    bottomPaddingLeft + systemBars.left,
                    bottomPaddingTop,
                    bottomPaddingRight + systemBars.right,
                    bottomPaddingBottom + systemBars.bottom);
            return insets;
        });
    }

    private void setupControls() {
        binding.btnClose.setOnClickListener(v -> finish());
        binding.btnLanguage.setOnClickListener(v -> showLanguageDialog());
        binding.btnTorch.setOnClickListener(v -> {
            if (cameraController != null) {
                cameraController.enableTorch(!torchEnabled);
            }
        });
        binding.btnApplyAddress.setOnClickListener(v -> {
            if (currentCandidate != null) {
                deliverResult(currentCandidate);
            }
        });
    }

    private void showLanguageDialog() {
        final List<MlKitAddressExtractor.LanguageOption> languages = MlKitAddressExtractor.SUPPORTED_LANGUAGES;
        final CharSequence[] labels = new CharSequence[languages.size()];
        int checkedIndex = 0;
        for (int i = 0; i < languages.size(); i++) {
            final MlKitAddressExtractor.LanguageOption option = languages.get(i);
            labels[i] = option.displayName();
            if (option.modelId().equals(selectedLanguage.modelId())) {
                checkedIndex = i;
            }
        }

        binding.ivScannerLanguageChevron.setImageResource(R.drawable.ic_expand_less);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.scanner_language_dialog_title)
                .setSingleChoiceItems(labels, checkedIndex, (dialog, which) -> {
                    final MlKitAddressExtractor.LanguageOption chosen = languages.get(which);
                    if (!chosen.modelId().equals(selectedLanguage.modelId())) {
                        settingsPreferences.setAddressScannerLanguage(chosen.modelId());
                        applySelectedLanguage(chosen);
                    }
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.scanner_cancel, null)
                .setOnDismissListener(dialog ->
                        binding.ivScannerLanguageChevron.setImageResource(R.drawable.ic_expand_more))
                .show();
    }

    private void applySelectedLanguage(@NonNull final MlKitAddressExtractor.LanguageOption language) {
        selectedLanguage = language;
        binding.tvScannerLanguage.setText(language.displayName());
        if (addressExtractor != null) {
            addressExtractor.close();
        }
        stabilizer.reset();
        extractionInFlight.set(false);
        currentCandidate = null;
        binding.cardDetectedAddress.setVisibility(View.GONE);
        addressExtractor = MlKitAddressExtractor.forModelId(language.modelId());
        prepareAddressModel();
    }

    private void setupScrimCutoutSync() {
        final View.OnLayoutChangeListener listener =
                (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> updateScrimCutout();
        binding.scanFrame.addOnLayoutChangeListener(listener);
        binding.scannerScrim.addOnLayoutChangeListener(listener);
    }

    private void updateScrimCutout() {
        if (binding.scanFrame.getWidth() <= 0 || binding.scanFrame.getHeight() <= 0) {
            return;
        }
        binding.scannerScrim.getLocationInWindow(scrimLocation);
        binding.scanFrame.getLocationInWindow(scanFrameLocation);
        final float left = scanFrameLocation[0] - scrimLocation[0];
        final float top = scanFrameLocation[1] - scrimLocation[1];
        final float cornerRadiusPx = PixelConverter
                .of(getResources().getDisplayMetrics())
                .dpToPx(SCAN_FRAME_CORNER_RADIUS_DP);
        binding.scannerScrim.setCutoutRect(
                left,
                top,
                left + binding.scanFrame.getWidth(),
                top + binding.scanFrame.getHeight(),
                cornerRadiusPx);
    }

    private void prepareAddressModel() {
        final MlKitAddressExtractor activeExtractor = addressExtractor;
        if (activeExtractor == null) {
            return;
        }
        binding.tvScannerHint.setOnClickListener(null);
        binding.tvScannerHint.setClickable(false);
        activeExtractor.prepareModel(
                () -> {
                    if (!isFinishing() && !isDestroyed() && addressExtractor == activeExtractor) {
                        binding.tvScannerHint.setText(R.string.scanner_model_downloading);
                    }
                },
                () -> {
                    if (!isFinishing() && !isDestroyed() && addressExtractor == activeExtractor) {
                        binding.tvScannerHint.setText(R.string.scanner_hint);
                    }
                },
                error -> {
                    if (!isFinishing() && !isDestroyed() && addressExtractor == activeExtractor) {
                        binding.tvScannerHint.setText(R.string.scanner_model_download_failed);
                        binding.tvScannerHint.setClickable(true);
                        binding.tvScannerHint.setOnClickListener(v -> prepareAddressModel());
                    }
                });
    }

    private boolean hasCameraPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void showPermissionOverlay() {
        binding.layoutPermissionRequired.setVisibility(View.VISIBLE);
        final boolean permanentlyDenied = permissionRequested
                && !ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.CAMERA);
        if (permanentlyDenied) {
            binding.btnPermissionAction.setText(R.string.scanner_permission_settings);
            binding.btnPermissionAction.setOnClickListener(v -> openAppSettings());
        } else {
            binding.btnPermissionAction.setText(R.string.scanner_permission_grant);
            binding.btnPermissionAction.setOnClickListener(v -> {
                permissionRequested = true;
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
            });
        }
    }

    private void hidePermissionOverlay() {
        binding.layoutPermissionRequired.setVisibility(View.GONE);
    }

    private void openAppSettings() {
        final Intent intent = new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", getPackageName(), null));
        startActivity(intent);
    }

    private void startCamera() {
        if (cameraStarted) {
            return;
        }
        cameraStarted = true;

        textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        final LifecycleCameraController controller = new LifecycleCameraController(this);
        cameraController = controller;
        controller.setEnabledUseCases(CameraController.IMAGE_ANALYSIS);
        controller.setCameraSelector(CameraSelector.DEFAULT_BACK_CAMERA);
        controller.setImageAnalysisBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST);

        final MlKitAnalyzer mlKitAnalyzer = new MlKitAnalyzer(
                List.of(textRecognizer),
                ImageAnalysis.COORDINATE_SYSTEM_VIEW_REFERENCED,
                ContextCompat.getMainExecutor(this),
                this::onMlKitResult);
        controller.setImageAnalysisAnalyzer(cameraExecutor, mlKitAnalyzer);

        binding.previewView.setController(controller);
        controller.bindToLifecycle(this);

        controller.getTorchState().observe(this, state -> {
            torchEnabled = state != null && state == TorchState.ON;
            binding.btnTorch.setImageResource(torchEnabled ? R.drawable.ic_flash_on : R.drawable.ic_flash_off);
            binding.btnTorch.setContentDescription(
                    getString(torchEnabled ? R.string.scanner_torch_on : R.string.scanner_torch_off));
        });

        controller.getInitializationFuture().addListener(() -> {
            try {
                controller.getInitializationFuture().get();
                final CameraInfo cameraInfo = controller.getCameraInfo();
                final boolean hasFlash = cameraInfo != null && cameraInfo.hasFlashUnit();
                binding.btnTorch.setVisibility(hasFlash ? View.VISIBLE : View.INVISIBLE);
            } catch (ExecutionException | InterruptedException e) {
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                Toast.makeText(this, R.string.scanner_camera_unavailable, Toast.LENGTH_LONG).show();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void onMlKitResult(@NonNull final MlKitAnalyzer.Result result) {
        if (resultDelivered
                || isFinishing()
                || isDestroyed()
                || textRecognizer == null
                || addressExtractor == null
                || !addressExtractor.isModelReady()) {
            return;
        }
        final Text recognizedText = result.getValue(textRecognizer);
        if (recognizedText == null) {
            return;
        }
        if (!extractionInFlight.compareAndSet(false, true)) {
            return;
        }

        final List<String> linesInFrame = extractLinesInsideScanFrame(recognizedText);
        if (linesInFrame.isEmpty()) {
            extractionInFlight.set(false);
            handleExtractedAddress(null);
            return;
        }

        final MlKitAddressExtractor activeExtractor = addressExtractor;
        activeExtractor.extractAddress(linesInFrame, optionalAddress -> {
            extractionInFlight.set(false);
            if (addressExtractor == activeExtractor) {
                handleExtractedAddress(optionalAddress.orElse(null));
            }
        });
    }

    private void handleExtractedAddress(@Nullable final String extractedAddress) {
        if (resultDelivered || isFinishing() || isDestroyed()) {
            return;
        }
        final AddressScanStabilizer.Update update = stabilizer.onFrameResult(extractedAddress);
        currentCandidate = update.displayCandidate();
        if (currentCandidate != null) {
            binding.tvDetectedAddress.setText(currentCandidate);
            binding.cardDetectedAddress.setVisibility(View.VISIBLE);
        } else {
            binding.cardDetectedAddress.setVisibility(View.GONE);
        }

        if (update.confirmedAddress() != null) {
            deliverResult(update.confirmedAddress());
        }
    }

    @NonNull
    private List<String> extractLinesInsideScanFrame(@NonNull final Text recognizedText) {
        updateScanFrameRect();
        if (scanFrameRect.isEmpty()) {
            return List.of();
        }

        final List<Text.TextBlock> blocks = new ArrayList<>(recognizedText.getTextBlocks());
        blocks.sort(Comparator.comparingInt(block -> {
            final Rect box = block.getBoundingBox();
            return box != null ? box.top : Integer.MAX_VALUE;
        }));

        final List<String> result = new ArrayList<>();
        for (final Text.TextBlock block : blocks) {
            final List<Text.Line> lines = new ArrayList<>(block.getLines());
            lines.sort(Comparator.comparingInt(line -> {
                final Rect box = line.getBoundingBox();
                return box != null ? box.top : Integer.MAX_VALUE;
            }));
            for (final Text.Line line : lines) {
                final Rect box = line.getBoundingBox();
                if (box != null && scanFrameRect.contains(box.centerX(), box.centerY())) {
                    result.add(line.getText());
                }
            }
        }
        return result;
    }

    private void updateScanFrameRect() {
        if (binding.scanFrame.getWidth() <= 0 || binding.scanFrame.getHeight() <= 0) {
            scanFrameRect.setEmpty();
            return;
        }
        binding.previewView.getLocationInWindow(previewLocation);
        binding.scanFrame.getLocationInWindow(scanFrameLocation);
        final int left = scanFrameLocation[0] - previewLocation[0];
        final int top = scanFrameLocation[1] - previewLocation[1];
        scanFrameRect.set(
                left,
                top,
                left + binding.scanFrame.getWidth(),
                top + binding.scanFrame.getHeight());
    }

    private void deliverResult(@NonNull final String address) {
        if (resultDelivered) {
            return;
        }
        resultDelivered = true;
        if (cameraController != null) {
            cameraController.clearImageAnalysisAnalyzer();
        }
        final Intent data = new Intent();
        data.putExtra(EXTRA_SCANNED_ADDRESS, address);
        setResult(RESULT_OK, data);
        finish();
    }
}
