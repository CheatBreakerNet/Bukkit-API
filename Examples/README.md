# CheatBreaker Bukkit API Examples
These small examples will help you get started with implementing the CB API into your plugins.


## Reporting an issue

If you suspect an issue you can submit one [here](https://github.com/CheatBreakerNet/Bukkit-API/issues).

## Build an example

Install Maven and a JDK, then run these commands from the repository root.

```sh
git submodule update --init --recursive
mvn -f NetHandler/pom.xml clean install
mvn clean install
mvn -f Examples/<example_name>/pom.xml clean package
```

Each example uses the highest CheatBreakerAPI version Maven can resolve. Run `mvn install` at the repository root after changing the API. If a higher version is already installed, Maven will prefer it. Maven does not download jars from GitHub Releases.

## Contributing

You can submit a [pull request](https://github.com/CheatBreakerNet/Bukkit-API/pulls) with your changes.
