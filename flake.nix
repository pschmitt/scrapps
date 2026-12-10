{
  description = "Scrapps Android development environment";

  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";
    android-nixpkgs = {
      url = "github:tadfisher/android-nixpkgs";
      inputs.nixpkgs.follows = "nixpkgs";
    };
    ci-workflows = {
      url = "github:pschmitt/ci-workflows";
      flake = false;
    };
  };

  outputs =
    {
      nixpkgs,
      android-nixpkgs,
      ci-workflows,
      ...
    }:
    let
      system = "x86_64-linux";
      pkgs = import nixpkgs {
        inherit system;
        config.allowUnfree = true;
      };

      androidEnv = import "${ci-workflows}/nix/devshells.nix" {
        inherit pkgs android-nixpkgs system;
        appName = "Scrapps";
        # app/build.gradle.kts: compileSdk = 36; AGP 8.13 defaults to build-tools 35.0.0
        buildToolsVersion = "35.0.0";
        platformVersion = "36";
        jdk = pkgs.jdk17;
        screenshotsSystemImage = null;
      };
    in
    {
      devShells.${system} = androidEnv.devShells;
      formatter.${system} = pkgs.nixfmt;
    };
}
