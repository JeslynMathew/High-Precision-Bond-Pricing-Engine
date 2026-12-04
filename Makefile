.PHONY: run build test demo serve clean

# One command: build -> full test suite -> end-to-end pricing of the sample data + benchmark.
run: build test demo

build:
	sh scripts/build.sh

test:
	sh scripts/test.sh

demo:
	java -jar build/yubi-pricing.jar demo data/sample_bonds.csv 20000

serve:
	java -jar build/yubi-pricing.jar serve 8080

clean:
	rm -rf build out
