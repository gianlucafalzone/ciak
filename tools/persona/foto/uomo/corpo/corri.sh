P="${PYTHON:-python}"
$P modello.py 2>&1| grep -i error; timeout 110 $P flusso.py 2>&1 | tail -1 | cut -c1-300 && $P prova.py 2>&1 | tail -1
