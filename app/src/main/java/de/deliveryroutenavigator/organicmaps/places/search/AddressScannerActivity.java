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

import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.databinding.ActivityAddressScannerBinding;

public class AddressScannerActivity extends AppCompatActivity {

    public static final String EXTRA_SCANNED_ADDRESS = "extra_scanned_address";

    private ActivityAddressScannerBinding binding;
    private final AddressScanStabilizer stabilizer = new AddressScanStabilizer();
    private final ExecutorService cameraExecutor = Executors.newSingleThreadExecutor();
    private final int[] previewLocation = new int[2];
    private final int[] scanFrameLocation = new int[2];
    private final Rect scanFrameRect = new Rect();

    @Nullable
    private LifecycleCameraController cameraController;
    @Nullable
    private TextRecognizer textRecognizer;
    @Nullable
    private GermanAddressExtractor.ExtractedAddress currentCandidate;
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

        applyInsets();
        setupControls();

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
        binding.btnTorch.setOnClickListener(v -> {
            if (cameraController != null) {
                cameraController.enableTorch(!torchEnabled);
            }
        });
        binding.btnApplyAddress.setOnClickListener(v -> {
            if (currentCandidate != null) {
                deliverResult(currentCandidate.formattedQuery());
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
        if (resultDelivered || isFinishing() || isDestroyed() || textRecognizer == null) {
            return;
        }
        final Text recognizedText = result.getValue(textRecognizer);
        if (recognizedText == null) {
            return;
        }

        final List<GermanAddressExtractor.TextLineInput> lineInputs = extractOrderedLines(recognizedText);
        final Optional<GermanAddressExtractor.ExtractedAddress> extracted =
                GermanAddressExtractor.extract(lineInputs);
        final AddressScanStabilizer.Update update = stabilizer.onFrameResult(extracted.orElse(null));

        currentCandidate = update.displayCandidate();
        if (currentCandidate != null) {
            binding.tvDetectedAddress.setText(currentCandidate.formattedQuery());
            binding.cardDetectedAddress.setVisibility(View.VISIBLE);
        } else {
            binding.cardDetectedAddress.setVisibility(View.GONE);
        }

        if (update.confirmedAddress() != null) {
            deliverResult(update.confirmedAddress().formattedQuery());
        }
    }

    @NonNull
    private List<GermanAddressExtractor.TextLineInput> extractOrderedLines(@NonNull final Text recognizedText) {
        updateScanFrameRect();

        final List<Text.TextBlock> blocks = new ArrayList<>(recognizedText.getTextBlocks());
        blocks.sort(Comparator.comparingInt(block -> {
            final Rect box = block.getBoundingBox();
            return box != null ? box.top : Integer.MAX_VALUE;
        }));

        final List<GermanAddressExtractor.TextLineInput> result = new ArrayList<>();
        for (final Text.TextBlock block : blocks) {
            final List<Text.Line> lines = new ArrayList<>(block.getLines());
            lines.sort(Comparator.comparingInt(line -> {
                final Rect box = line.getBoundingBox();
                return box != null ? box.top : Integer.MAX_VALUE;
            }));
            for (final Text.Line line : lines) {
                final Rect box = line.getBoundingBox();
                final boolean insideFocus = box != null
                        && !scanFrameRect.isEmpty()
                        && Rect.intersects(scanFrameRect, box);
                final float height = box != null ? box.height() : 0f;
                result.add(new GermanAddressExtractor.TextLineInput(line.getText(), insideFocus, height));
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
