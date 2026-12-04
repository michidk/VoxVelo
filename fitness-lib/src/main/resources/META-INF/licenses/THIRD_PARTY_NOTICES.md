# Third-party notices

VoxVelo's own code is MIT licensed. See `LICENSE_voxvelo_fitness_lib` in the mod jar.

The Fitness Library may bundle VeloCore as `natives/<platform>/velocore.dll`, `libvelocore.so`
or `libvelocore.dylib`. VeloCore is a separate MIT licensed project. Its license is included in
`velocore-LICENSE.txt`; its dependencies and their full license texts are in `velocore-THIRD-PARTY.txt`.
Gradle resolves these notices from the same immutable VeloCore revision as the Java bindings.

VeloCore uses btleplug for Bluetooth and mdns-sd for OpenBikeControl network discovery. The Java jar
no longer bundles JmDNS. See VeloCore's notices for each native dependency's license.
