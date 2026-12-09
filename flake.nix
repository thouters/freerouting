{
  description = "Freerouting with fixed via locations (router.via_locations), branch fixed-via-locations";

  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";

  outputs =
    { self, nixpkgs }:
    let
      systems = [
        "x86_64-linux"
        "aarch64-linux"
      ];
      forEachSystem = f: nixpkgs.lib.genAttrs systems (system: f nixpkgs.legacyPackages.${system});
    in
    {
      packages = forEachSystem (pkgs: rec {
        # nixpkgs' freerouting (Java 25, Gradle 9), built from this tree. Gradle dependencies
        # are pinned in nix/deps.json; refresh after changing build.gradle with
        #   nix build .#freerouting.mitmCache.updateScript && ./result
        freerouting = pkgs.freerouting.overrideAttrs (
          finalAttrs: old: {
            version = "2.6.1-viagrid";
            src = pkgs.lib.cleanSource self;
            mitmCache = pkgs.gradle_9.fetchDeps {
              pkg = finalAttrs.finalPackage;
              data = ./nix/deps.json;
            };
            # Reproducible build: no git call, build date from SOURCE_DATE_EPOCH, fixed user.
            env = (old.env or { }) // {
              BUILD_REVISION = "fixed-via-locations";
            };
            postPatch = ''
              substituteInPlace build.gradle \
                --replace-fail "def buildDateTime = new Date()" \
                  "def buildDateTime = new Date((System.getenv('SOURCE_DATE_EPOCH') ?: '0').toLong() * 1000); TimeZone.setDefault(TimeZone.getTimeZone('UTC'))" \
                --replace-fail "System.properties['user.name']" "'nixbld'"
            '';
            # The unit tests run in CI, not in the package build.
            doCheck = false;
          }
        );
        default = freerouting;
      });

      apps = forEachSystem (pkgs: {
        default = {
          type = "app";
          program = "${self.packages.${pkgs.stdenv.hostPlatform.system}.freerouting}/bin/freerouting";
        };
      });
    };
}
