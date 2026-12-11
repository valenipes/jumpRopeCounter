{
  description = "Jump Rope Counter development environment (Android + Python analysis)";

  # nixpkgs pinned to the current channel (check the nixpkgs commit you use
  # with "nix flake metadata" and update if needed)
  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixpkgs-unstable";

  outputs = { self, nixpkgs }:
    let
      system = "x86_64-linux";
      pkgs = import nixpkgs {
        inherit system;
        config.allowUnfree = true;
      };

      # Python environment for the analysis scripts (see test/flake.nix)
      pythonEnv = pkgs.python3.withPackages (ps: with ps; [
        pip
        numpy
        pydub
        librosa
        scipy
        matplotlib
      ]);
    in
    {
      # Development shell: nix develop (from the repo root)
      # The Android tooling (JDK, Gradle, Android SDK, FFmpeg) stays here,
      # the Python packages come from test/flake.nix.
      devShells.${system} = {
        default = pkgs.mkShell {
          buildInputs = [
            pythonEnv
            pkgs.jdk21
            pkgs.gradle_8
            pkgs.android-tools
            pkgs.ffmpeg
            pkgs.git
          ];

          LANG = "C.UTF-8";
          LC_ALL = "C.UTF-8";
          JAVA_HOME = "${pkgs.jdk21}";

          # Android SDK: downloaded automatically by Gradle on the first build
          ANDROID_HOME = "/tmp/android-sdk-nix";
          ANDROID_SDK_ROOT = "/tmp/android-sdk-nix";

          shellHook = ''
            export ANDROID_HOME=/tmp/android-sdk-nix
            export ANDROID_SDK_ROOT=/tmp/android-sdk-nix

            # Creates local.properties for the Android project (repo root)
            echo "sdk.dir=$ANDROID_HOME" > local.properties

            echo "=========================================="
            echo "  Jump Rope Counter development environment"
            echo "=========================================="
            echo ""
            echo "Python: $(python3 --version)"
            echo "Java:   $(java --version | head -1)"
            echo "ADB:    $(adb version | head -1)"
            echo "FFmpeg: $(ffmpeg -version 2>&1 | head -1)"
            echo ""
            echo "Android SDK: $ANDROID_HOME"
            echo "(Gradle will download it automatically on the first build)"
            echo ""
            echo "--- Useful commands ---"
            echo "Test the counting logic (from the repo root):"
            echo "  python test/run_test.py"
            echo ""
            echo "Analyze a single audio file:"
            echo "  python test/jump_counter.py --plot test/97.wav"
            echo ""
            echo "Build Android APK:"
            echo "  ./gradlew assembleDebug"
            echo ""
            echo "Install on device:"
            echo "  adb install -r app/build/outputs/apk/debug/app-debug.apk"
            echo ""
          '';
        };

        # Python-only shell: nix develop --flake .#python (from the repo root)
        # Same Python packages, without the Android tooling.
        python = pkgs.mkShell {
          packages = [ pythonEnv ];
          shellHook = ''
            echo "Python analysis environment (test/): $(python3 --version)"
          '';
        };
      };
    };
}